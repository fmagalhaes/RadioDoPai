package pt.radiodopai.soloistprobe;

import pt.radiodopai.spotify.DnsBridge;

import android.app.Activity;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Bundle;
import android.system.Os;
import android.system.ErrnoException;
import android.system.OsConstants;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.net.InetAddress;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local development probe, run under a regular Android application UID. */
public final class ProbeActivity extends Activity {
    private static final String DEVICE_NAME = "Radio do Pai - teste Spotify";
    private static final Pattern ZERO_CONF = Pattern.compile("ZeroConf service on port (\\d+) path (\\S+)");
    private Process child;
    private boolean closed;
    private volatile boolean listening;
    private DnsBridge dns;
    private NsdManager.RegistrationListener registration;
    private TextView result;
    private Button verify;
    private Button start;
    private Button stop;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24, 96, 24, 24);
        verify = new Button(this);
        verify.setText("Verificar versão do Soloist");
        start = new Button(this);
        start.setText("Ativar Spotify Connect (teste)");
        stop = new Button(this);
        stop.setText("Parar teste Spotify");
        stop.setEnabled(false);
        result = new TextView(this);
        result.setTextIsSelectable(true);
        layout.addView(verify);
        layout.addView(start);
        layout.addView(stop);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(result);
        layout.addView(scroll);
        setContentView(layout);
        verify.setOnClickListener(v -> verifyVersion());
        start.setOnClickListener(v -> startConnect());
        stop.setOnClickListener(v -> stopConnect());
        if ("connect".equals(getIntent().getStringExtra("mode"))) startConnect();
        else verifyVersion();
    }

    private void verifyVersion() {
        verify.setEnabled(false);
        start.setEnabled(false);
        result.setText("A verificar o motor…");
        new Thread(() -> {
            String message;
            File report = new File(getFilesDir(), "version.txt");
            File summary = new File(getFilesDir(), "result.txt");
            try {
                Files.deleteIfExists(summary.toPath());
                ProcessBuilder command = soloistCommand("--version");
                command.redirectErrorStream(true);
                command.redirectOutput(report);
                Process process;
                synchronized (this) {
                    if (closed) return;
                    process = command.start();
                    child = process;
                }
                if (!process.waitFor(15, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IllegalStateException("O motor não respondeu em 15 segundos.");
                }
                message = "Código de saída: " + process.exitValue() + "\n"
                        + new String(Files.readAllBytes(report.toPath()), StandardCharsets.UTF_8);
            } catch (Exception e) {
                message = "Falha: " + e.getMessage();
            }
            synchronized (this) {
                child = null;
                if (closed) return;
            }
            try {
                Files.write(summary.toPath(), message.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {
                // The on-screen message remains available.
            }
            String finalMessage = message;
            runOnUiThread(() -> {
                result.setText(finalMessage);
                verify.setEnabled(true);
                start.setEnabled(true);
            });
        }, "soloist-probe").start();
    }

    private void startConnect() {
        startForegroundService(new Intent(this, ProbeService.class));
        verify.setEnabled(false);
        start.setEnabled(false);
        stop.setEnabled(true);
        listening = true;
        result.setText("A iniciar o Spotify Connect…");
        new Thread(() -> {
            File data = new File(getFilesDir(), "data");
            File key = new File(getFilesDir(), "pending.key");
            File fifo = new File(getCacheDir(), "pcm.fifo");
            Thread reader = null;
            try {
                Files.deleteIfExists(new File(getFilesDir(), "connect.txt").toPath());
                Files.deleteIfExists(new File(getFilesDir(), "pcm.txt").toPath());
                if (!new File(getApplicationInfo().nativeLibraryDir, "libsqpulse.so").isFile()) {
                    throw new IllegalStateException("Este teste requer o runtime de compatibilidade.");
                }
                dns = new DnsBridge(new File(getFilesDir(), "dns.txt"));
                if (key.isFile()) {
                    ProcessBuilder setup = soloistCommand("setup-api-key", "--data-dir", data.getAbsolutePath());
                    setup.redirectInput(key).redirectErrorStream(true);
                    setup.redirectOutput(new File(getFilesDir(), "setup.log"));
                    Process process = launch(setup);
                    if (!process.waitFor(15, TimeUnit.SECONDS) || process.exitValue() != 0) {
                        process.destroyForcibly();
                        throw new IllegalStateException("O Soloist não guardou a chave.");
                    }
                    Files.delete(key.toPath());
                }
                if (!listening) return;
                Files.deleteIfExists(fifo.toPath());
                Os.mkfifo(fifo.getAbsolutePath(), 0600);
                FileDescriptor pcm = Os.open(fifo.getAbsolutePath(), OsConstants.O_RDWR | OsConstants.O_NONBLOCK, 0);
                reader = new Thread(() -> readPcm(pcm), "soloist-pcm");
                reader.start();
                ProcessBuilder command = soloistCommand("-n", DEVICE_NAME, "--data-dir", data.getAbsolutePath(),
                        "--cache-dir", new File(getCacheDir(), "soloist").getAbsolutePath(), "--cache-size", "100",
                        "--ws", "127.0.0.1:0", "--initial-volume", "100", "--volume-normalization", "off",
                        "--integrator-name", "radiodopai", "--verbose");
                command.environment().put("SQUARE_PCM_FIFO", fifo.getAbsolutePath());
                command.redirectErrorStream(true);
                Process process = launch(command);
                try (BufferedReader lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = lines.readLine()) != null) {
                        line = line.replaceAll("\\u001B\\[[0-9;]*m", "");
                        Matcher discovery = ZERO_CONF.matcher(line);
                        if (discovery.find()) {
                            int port = Integer.parseInt(discovery.group(1));
                            String path = discovery.group(2);
                            publish("Spotify Connect disponível na porta " + port + " " + path);
                            runOnUiThread(() -> announce(port, path));
                        } else if (line.contains("SQSECCOMP syscall=") || line.contains("SQLAUNCH")
                                || line.contains("CURL error:") || line.contains("SQPCM ")
                                || line.toLowerCase(java.util.Locale.ROOT).contains("failed to initialize audio")) {
                            // These diagnostic messages contain process/format information only.
                            publish(line);
                        }
                    }
                }
                publish("Soloist terminou com código " + process.waitFor());
            } catch (Exception e) {
                publish("Falha no teste: " + e.getMessage());
            } finally {
                listening = false;
                if (reader != null) {
                    try { reader.join(2000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                }
                if (dns != null) {
                    try { dns.close(); } catch (Exception ignored) { }
                    dns = null;
                }
                try { Files.deleteIfExists(fifo.toPath()); } catch (Exception ignored) { }
                synchronized (this) {
                    if (child != null && child.isAlive()) child.destroyForcibly();
                    child = null;
                }
                runOnUiThread(() -> {
                    withdraw();
                    stopService(new Intent(this, ProbeService.class));
                    verify.setEnabled(true);
                    start.setEnabled(true);
                    stop.setEnabled(false);
                });
            }
        }, "soloist-connect").start();
    }

    private synchronized Process launch(ProcessBuilder builder) throws Exception {
        if (closed || !listening) throw new IllegalStateException("Teste terminado.");
        child = builder.start();
        return child;
    }

    private void publish(String message) {
        try {
            Files.write(new File(getFilesDir(), "connect.txt").toPath(), (message + "\n").getBytes(StandardCharsets.UTF_8),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ignored) { }
        runOnUiThread(() -> result.append("\n" + message));
    }

    private void announce(int port, String path) {
        if (!listening || closed || port < 1 || port > 65535) return;
        withdraw();
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName(DEVICE_NAME);
        info.setServiceType("_spotify-connect._tcp");
        info.setPort(port);
        info.setAttribute("CPath", path);
        info.setAttribute("VERSION", "1.0");
        info.setAttribute("Stack", "SP");
        NsdManager manager = getSystemService(NsdManager.class);
        registration = new NsdManager.RegistrationListener() {
            @Override public void onServiceRegistered(NsdServiceInfo service) { publish("Anúncio Spotify Connect registado."); }
            @Override public void onRegistrationFailed(NsdServiceInfo service, int code) { publish("Falha de anúncio: " + code); }
            @Override public void onServiceUnregistered(NsdServiceInfo service) { }
            @Override public void onUnregistrationFailed(NsdServiceInfo service, int code) { }
        };
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration);
    }

    private void withdraw() {
        if (registration == null) return;
        try { getSystemService(NsdManager.class).unregisterService(registration); }
        catch (IllegalArgumentException ignored) { }
        registration = null;
    }

    private void readPcm(FileDescriptor fd) {
        long bytes = 0;
        long nonZero = 0;
        int rate = 0, channels = 0, encoding = 0;
        byte[] header = new byte[12];
        try {
            while (readFully(fd, header)) {
                ByteBuffer fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                if (fields.getInt() != 0x43505153) throw new IllegalStateException("Cabeçalho PCM inválido.");
                byte type = fields.get();
                int size = fields.getInt(8);
                if (size < 0 || size > 1_048_576) throw new IllegalStateException("Tamanho PCM inválido.");
                byte[] payload = new byte[size];
                if (!readFully(fd, payload)) break;
                if (type == 'H' && size == 12) {
                    ByteBuffer format = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN);
                    rate = format.getInt(); channels = format.getInt(); encoding = format.getInt();
                } else if (type == 'A') {
                    bytes += size;
                    for (byte value : payload) if (value != 0) nonZero++;
                    String summary = "PCM: " + rate + " Hz, " + channels + " canais, formato " + encoding
                            + ", " + bytes + " bytes, " + nonZero + " bytes diferentes de zero\n";
                    Files.write(new File(getFilesDir(), "pcm.txt").toPath(), summary.getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Exception e) {
            if (listening) publish("Falha PCM: " + e.getMessage());
        } finally {
            try { Os.close(fd); } catch (ErrnoException ignored) { }
        }
    }

    private boolean readFully(FileDescriptor fd, byte[] bytes) throws Exception {
        int offset = 0;
        while (listening && offset < bytes.length) {
            try {
                int length = Os.read(fd, bytes, offset, bytes.length - offset);
                if (length > 0) offset += length;
                else Thread.sleep(20);
            } catch (ErrnoException e) {
                if (e.errno != OsConstants.EAGAIN) throw e;
                Thread.sleep(20);
            }
        }
        return offset == bytes.length && listening;
    }

    private synchronized void stopConnect() {
        listening = false;
        if (child != null) child.destroyForcibly();
        withdraw();
    }

    private ProcessBuilder soloistCommand(String... arguments) throws Exception {
        File nativeDir = new File(getApplicationInfo().nativeLibraryDir);
        File executable = new File(getFilesDir(), "soloist");
        File launcher = new File(nativeDir, "libsqlaunch.so");
        if (!executable.isFile()) {
            throw new IllegalStateException("Instala primeiro o motor de teste.");
        }
        List<String> command = new ArrayList<>();
        if (launcher.isFile()) {
            File runtime = new File(getFilesDir(), "compat");
            runtime.mkdirs();
            String[][] links = {
                {"ld-linux-aarch64.so.1", "libsqld.so"}, {"libc.so.6", "libsqc.so"},
                {"libm.so.6", "libsqm.so"}, {"libpthread.so.0", "libsqpthread.so"},
                {"libdl.so.2", "libsqdl.so"}, {"librt.so.1", "libsqrt.so"},
                {"libgcc_s.so.1", "libsqgcc.so"}, {"libatomic.so.1", "libsqatomic.so"},
                {"libpulse.so.0", "libsqpulse.so"}
            };
            for (String[] link : links) {
                File target = new File(nativeDir, link[1]);
                File alias = new File(runtime, link[0]);
                if (!target.isFile()) throw new IllegalStateException("Falta " + link[1]);
                Files.deleteIfExists(alias.toPath());
                Os.symlink(target.getAbsolutePath(), alias.getAbsolutePath());
            }
            command.addAll(Arrays.asList(launcher.getAbsolutePath(), executable.getAbsolutePath(),
                    new File(nativeDir, "libsqld.so").getAbsolutePath(), "--library-path",
                    runtime.getAbsolutePath(), "@BIN"));
        } else {
            command.addAll(Arrays.asList(new File(nativeDir, "libsoloist_loader.so").getAbsolutePath(),
                    "--library-path", new File(getFilesDir(), "runtime").getAbsolutePath(),
                    executable.getAbsolutePath()));
        }
        command.addAll(Arrays.asList(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(getFilesDir());
        builder.environment().put("HOME", getFilesDir().getAbsolutePath());
        builder.environment().put("TMPDIR", getCacheDir().getAbsolutePath());
        builder.environment().put("GLIBC_TUNABLES", "glibc.pthread.rseq=0");
        if (launcher.isFile()) {
            builder.environment().put("SQ_LD_AUDIT", new File(nativeDir, "libsqaudit.so").getAbsolutePath());
            String preload = new File(nativeDir, "libsqguard.so").getAbsolutePath();
            if (dns != null) {
                preload += ":" + new File(nativeDir, "libsqdns.so").getAbsolutePath();
                builder.environment().put("RADIO_DNS_SOCKET", dns.name);
            }
            builder.environment().put("SQ_LD_PRELOAD", preload);
            builder.environment().put("SSL_CERT_FILE", writeNetworkConfiguration().getAbsolutePath());
        }
        return builder;
    }

    private File writeNetworkConfiguration() throws Exception {
        ConnectivityManager manager = getSystemService(ConnectivityManager.class);
        LinkProperties network = manager.getLinkProperties(manager.getActiveNetwork());
        StringBuilder resolver = new StringBuilder();
        if (network != null) {
            for (InetAddress server : network.getDnsServers()) {
                resolver.append("nameserver ").append(server.getHostAddress()).append('\n');
            }
        }
        Files.write(new File(getFilesDir(), "r").toPath(), resolver.toString().getBytes(StandardCharsets.US_ASCII));

        KeyStore roots = KeyStore.getInstance("AndroidCAStore");
        roots.load(null);
        StringBuilder bundle = new StringBuilder();
        Enumeration<String> aliases = roots.aliases();
        Base64.Encoder encoder = Base64.getMimeEncoder(64, new byte[]{'\n'});
        while (aliases.hasMoreElements()) {
            Certificate cert = roots.getCertificate(aliases.nextElement());
            if (cert == null) continue;
            bundle.append("-----BEGIN CERTIFICATE-----\n");
            bundle.append(encoder.encodeToString(cert.getEncoded()));
            bundle.append("\n-----END CERTIFICATE-----\n");
        }
        File file = new File(getFilesDir(), "ca.pem");
        Files.write(file.toPath(), bundle.toString().getBytes(StandardCharsets.US_ASCII));
        return file;
    }

    @Override protected synchronized void onDestroy() {
        closed = true;
        listening = false;
        if (child != null) child.destroyForcibly();
        withdraw();
        stopService(new Intent(this, ProbeService.class));
        super.onDestroy();
    }
}
