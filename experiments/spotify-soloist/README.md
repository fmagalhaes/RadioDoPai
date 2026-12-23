# Ensaio de compatibilidade do Spotify Soloist no Android

APK de diagnóstico autónomo para Android ARM64, com targetSdk 35 e sem root. O ensaio verifica a execução do motor oficial e permite anunciar um dispositivo Spotify Connect. A saída PCM é lida em memória e contabilizada, sem gravar a música. A [integração na app principal](../../README.md#spotify-connect-experimental) reutiliza as bibliotecas de compatibilidade deste ensaio.

## Preparação local

São necessários o SDK Android 35, Build Tools 35.0.0, NDK, JDK e Python 3. O ensaio usa uma instalação local de desenvolvimento. O binário Soloist e a chave pessoal são obtidos diretamente pelo utilizador, de acordo com as condições do Spotify. Os binários, bibliotecas e chave ficam fora do repositório.

1. Descarrega o [Soloist oficial para ARM64 Linux](https://developer.spotify.com/personal/documentation/soloist/reference/downloads-and-updates) e extrai o executável `soloist`.
2. Prepara uma pasta com as bibliotecas dos pacotes Debian ARM64 `libc6` (2.41-12+deb13u5), `libgcc-s1` (14.2.0-19) e `libatomic1` (14.2.0-19). Extrai também `libc6-dev` e `linux-libc-dev` para compilar a ligação ao DNS do Android. Usa os pacotes da distribuição Debian trixie e verifica as somas SHA-256 indicadas no respetivo índice. O diretório das bibliotecas é `usr/lib/aarch64-linux-gnu` dentro da pasta de extração.
3. Obtém o código do [Square](https://github.com/Lelonio/Square/tree/6f77d78084b8f4db2ee27b20dee6759f227e727c/soloist) no commit `6f77d78084b8f4db2ee27b20dee6759f227e727c`. O script de preparação confirma que as bibliotecas glibc deste projeto correspondem aos binários Debian, com as alterações de compatibilidade descritas pelo autor, e recompila os quatro auxiliares C a partir do código. As licenças GPL/LGPL e respetivas condições permanecem aplicáveis; conserva o código e os avisos de licença do Square e do Debian junto do ensaio local.
4. Define os caminhos para as pastas locais e compila. O resultado é colocado numa pasta temporária. As bibliotecas ficam no APK; o Soloist oficial fica num ficheiro local de preparação separado.

```sh
sdk="$HOME/Library/Android/sdk"
ndk="$sdk/ndk/30.0.15729638"
work="/private/tmp/radiodopai-soloist-probe"
runtime="/caminho/para/usr/lib/aarch64-linux-gnu"
source="/caminho/para/Square"
soloist="/caminho/para/soloist"

python3 experiments/spotify-soloist/prepare_compat.py \
  --source "$source" --runtime "$runtime" --ndk "$ndk" \
  --output "$work/compat"
python3 experiments/spotify-soloist/build.py \
  --sdk "$sdk" --runtime "$runtime" --soloist "$soloist" \
  --compat-runtime "$work/compat" --output "$work"
```

## Executar o ensaio

Escolhe explicitamente um dispositivo ARM64 de desenvolvimento ligado via ADB. Num emulador ARM64, usa o identificador devolvido por `adb devices`.

```sh
adb="$sdk/platform-tools/adb"
serial="emulator-5554"
pkg="pt.radiodopai.soloistprobe"
"$adb" -s "$serial" install -r "$work/soloist-probe.apk"
"$adb" -s "$serial" shell run-as "$pkg" mkdir -p files
"$adb" -s "$serial" shell -T run-as "$pkg" tar -xf - -C files < "$work/runtime.tar"
"$adb" -s "$serial" shell am start -n "$pkg/.ProbeActivity"
```

O resultado da versão é apresentado na app e em `files/result.txt`. O ensaio com a glibc original pode ser reproduzido omitindo `--compat-runtime` da compilação; a versão com as bibliotecas de compatibilidade deve devolver código 0.

Para o ensaio Spotify Connect, gera uma chave pessoal no [Spotify for Developers](https://developer.spotify.com/dashboard/soloist) e guarda-a num ficheiro privado local. O comando de preparação lê-a por stdin e o Soloist guarda a sua própria cópia no armazenamento privado da app. Nunca coloques a chave num argumento de comando nem no repositório.

```sh
keyfile="/caminho/para/chave-privada.txt"
"$adb" -s "$serial" shell -T "run-as $pkg sh -c 'umask 077; cat > files/pending.key'" < "$keyfile"
"$adb" -s "$serial" shell am force-stop "$pkg"
"$adb" -s "$serial" shell am start -n "$pkg/.ProbeActivity" --es mode connect
```

Seleciona **Radio do Pai - teste Spotify** no seletor de dispositivos da app oficial do Spotify e inicia uma música. O registo de descoberta e as estatísticas do PCM podem ser lidos através de ADB.

```sh
"$adb" -s "$serial" shell run-as "$pkg" cat files/connect.txt
"$adb" -s "$serial" shell run-as "$pkg" cat files/pcm.txt
```

O formato 1 corresponde a PCM de 16 bits, e o formato 2 a PCM de 32 bits em vírgula flutuante. A profundidade da fonte é disponibilizada separadamente pelo estado de reprodução da API WebSocket de Soloist. A porta fica em `files/data/ws.port` e é ligada apenas ao endereço de loopback do dispositivo. A opção **Parar teste Spotify** termina a sessão experimental.

Depois de guardar a chave com sucesso, é possível voltar a abrir a app **Teste Soloist** e tocar em **Ativar Spotify Connect (teste)** para repetir o teste.

A resolução de nomes da glibc pode falhar no Android mesmo com os servidores da rede configurados. O ensaio inclui uma biblioteca que pede as resoluções de nomes à app através de um socket Unix local, limitado ao mesmo UID. A app utiliza o resolvedor normal do Android (`InetAddress.getAllByName`), preservando a configuração e as escolhas de DNS do telefone. O contador de respostas e falhas está em `files/dns.txt`. Um serviço em primeiro plano mantém o ensaio disponível enquanto o utilizador abre o Spotify.
