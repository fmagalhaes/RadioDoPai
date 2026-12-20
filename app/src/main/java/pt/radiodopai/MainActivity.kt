package pt.radiodopai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : Activity() {
    private val green = Color.rgb(16, 60, 54)
    private val gold = Color.rgb(255, 200, 125)
    private val paper = Color.rgb(250, 245, 233)
    private val mid = Color.rgb(70, 98, 90)
    private val muted = Color.rgb(218, 232, 218)
    private val rust = Color.rgb(151, 57, 29)
    private val prefs by lazy { getSharedPreferences(PREFS, 0) }
    private var selected = 0
    private var pending: String? = null
    private lateinit var title: TextView
    private lateinit var subtitle: TextView
    private lateinit var state: TextView
    private lateinit var detail: TextView
    private lateinit var end: Button
    private val h = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            if (state.text.toString() != State.status) state.text = State.status
            val sub = State.detail.ifEmpty { "PIONEER   /   N-30" }
            if (detail.text.toString() != sub) detail.text = sub
            end.visibility = if (State.active) View.VISIBLE else View.GONE
            h.postDelayed(this, 450)
        }
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
    private fun box(col: Int, r: Int) = GradientDrawable().apply {
        setColor(col)
        cornerRadius = dp(r).toFloat()
    }

    private fun LinearLayout.add(v: View, top: Int = 0, height: Int = -2) {
        addView(v, LinearLayout.LayoutParams(-1, if (height > 0) dp(height) else height).apply { topMargin = dp(top) })
    }

    private fun label(t: String, size: Int, col: Int, bold: Boolean = false) = TextView(this).apply {
        text = t
        textSize = size.toFloat()
        setTextColor(col)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun action(t: String, bg: Int, fg: Int, click: () -> Unit) = Button(this).apply {
        text = t
        textSize = 17f
        isAllCaps = false
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(fg)
        background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x33000000), box(bg, 16), null)
        setPadding(dp(10), dp(13), dp(10), dp(13))
        minHeight = dp(55)
        stateListAnimator = null
        setOnClickListener { click() }
    }

    private fun update() {
        val st = stations[selected]
        title.text = if (st.isLocal) "Teste local" else st.name
        subtitle.text = if (st.isLocal) {
            "9 SEGUNDOS   /   FLAC"
        } else {
            st.description.ifBlank { st.group }.uppercase() + "   /   " + st.format
        }
    }

    private fun choose(index: Int) {
        selected = index
        if (!stations[index].isLocal) prefs.edit().putString("lastPath", stations[index].path).apply()
        update()
    }

    private fun select(group: String) {
        val scroll = ScrollView(this).apply { setBackgroundColor(paper) }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        scroll.addView(body)
        val dlg = AlertDialog.Builder(this).setTitle(if (group == PT) "Rádios portuguesas" else "Favoritas")
            .setView(scroll).setNegativeButton("Fechar", null).create()
        for (i in entries(group)) {
            val st = stations[i]
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(12), dp(10), dp(12))
                minimumHeight = dp(56)
                background = RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x22000000),
                    box(if (i == selected) muted else paper, 12),
                    null
                )
                setOnClickListener {
                    choose(i)
                    dlg.dismiss()
                }
                isFocusable = true
                isSelected = i == selected
            }
            val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            names.add(label(st.name, 17, green, true))
            if (st.description.isNotBlank()) names.add(label(st.description, 13, mid), 2)
            row.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(
                label(st.format, 12, if (st.format == "FLAC") paper else green, true).apply {
                    setPadding(dp(8), dp(5), dp(8), dp(5))
                    background = box(if (st.format == "FLAC") green else Color.rgb(237, 226, 205), 9)
                },
                LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(5) }
            )
            body.add(row, 2)
        }
        if (group == FAV) {
            body.add(label("Emissões encerradas", 15, mid, true), 18)
            body.add(label("Chill Out Zone  ·  2024\nMcIntosh Music  ·  2023", 15, mid), 6)
        }
        dlg.show()
    }

    private fun request(mode: String) {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            prefs.edit().putBoolean("asked", true).apply()
            pending = mode
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 44)
        } else {
            launch(mode)
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 44) {
            pending?.let { launch(it) }
            pending = null
        }
    }

    private fun launch(mode: String) {
        val cmd = Intent(this, RadioService::class.java).setAction(mode).putExtra("index", selected)
        try {
            if (mode == END) startService(cmd) else startForegroundService(cmd)
        } catch (_: Exception) {
            State.status = "Abre a aplicação e volta a tentar."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val remembered = prefs.getString("lastPath", null) ?: previousStation(prefs.getInt("station", 0))
        selected = stations.indexOfFirst { it.path == remembered }.coerceAtLeast(0)
        pending = savedInstanceState?.getString("pending")
        val page = ScrollView(this).apply {
            setBackgroundColor(paper)
            isFillViewport = true
        }
        if (Build.VERSION.SDK_INT >= 35) {
            page.setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val x = max(dp(19), (resources.displayMetrics.widthPixels - dp(520)) / 2)
            setPadding(x, dp(22), x, dp(28))
        }
        page.addView(panel, FrameLayout.LayoutParams(-1, -2))
        panel.add(label("Rádio do Pai", 34, green).also { it.typeface = Typeface.SERIF })
        detail = label("", 13, mid, true)
        panel.add(detail, 4)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(green, 24)
            setPadding(dp(20), dp(21), dp(20), dp(20))
        }
        panel.add(card, 20)
        subtitle = label("", 13, gold, true)
        title = label("", 32, paper, true)
        card.add(subtitle)
        card.add(title, 7)
        card.add(
            object : View(this) {
                val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND
                    color = gold
                }

                override fun onDraw(canvas: Canvas) {
                    val step = width / 53f
                    brush.strokeWidth = step * .48f
                    val y = height / 2f
                    for (i in 0..52) {
                        val v = y * (.05 + .81 * abs(sin(i * .23) * cos(i * .87)) + .07 * abs(cos(i * .48))).toFloat()
                        val x = step * (i + .5f)
                        canvas.drawLine(x, y - v, x, y + v, brush)
                    }
                }
            },
            10,
            54
        )
        card.add(action("Ouvir no Pioneer", gold, green) { request(PLAY) }, 15)
        val groups = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            isBaselineAligned = false
        }
        groups.addView(action("Favoritas", muted, green) { select(FAV) }, LinearLayout.LayoutParams(0, -1, 1f))
        groups.addView(action("Portugal", muted, green) { select(PT) }, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = dp(10) })
        panel.add(groups, 12)
        end = action("Parar e desligar a partilha", Color.rgb(249, 226, 210), rust) { launch(END) }
        panel.add(end, 10)
        state = label("", 17, green, true)
        state.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        panel.add(state, 18)
        panel.add(label("Preferes o comando?", 19, green, true), 22)
        panel.add(label("Ativa a lista e seleciona MUSIC SERVER › Radio do Pai Android no N-30. A Mellow Mix FLAC é a primeira opção.", 15, mid), 6)
        panel.add(action("Ativar lista no Music Server", muted, green) { request(MANUAL) }, 12)
        panel.add(
            label(
                "Usa apenas o Wi-Fi de casa. A lista fica acessível aos equipamentos da rede enquanto a partilha estiver ativa. Podes bloquear o ecrã. Toca em Parar quando terminares. A partilha desliga-se após 15 minutos sem transmissão.",
                14,
                mid
            ),
            17
        )
        panel.add(
            action("Teste local de 9 segundos", paper, green) {
                choose(stations.lastIndex)
                page.smoothScrollTo(0, 0)
            },
            8
        )
        update()
        setContentView(page)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pending", pending)
    }

    override fun onResume() {
        super.onResume()
        refresh.run()
    }

    override fun onPause() {
        h.removeCallbacks(refresh)
        super.onPause()
    }
}
