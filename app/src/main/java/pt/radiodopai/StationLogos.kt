package pt.radiodopai

import androidx.annotation.DrawableRes

@DrawableRes
internal fun stationLogoResource(station: Station): Int = when (station.canonicalPath()) {
    "mellow.flac", "principal.flac", "global.flac", "rock.flac" -> R.drawable.logo_paradise
    "jb.flac" -> R.drawable.logo_jb
    "cheese.flac" -> R.drawable.logo_cheese
    "bbc6.aac" -> R.drawable.logo_bbc6
    "smooth.aac" -> R.drawable.logo_smooth
    "jazz.flac" -> R.drawable.logo_jazz
    "naim.flac" -> R.drawable.logo_naim
    "classical.flac" -> R.drawable.logo_classical
    "bossa.mp3" -> R.drawable.logo_bossa
    "antena1.aac" -> R.drawable.logo_antena1
    "antena2.aac" -> R.drawable.logo_antena2
    "antena3.aac" -> R.drawable.logo_antena3
    "fado.aac" -> R.drawable.logo_fado
    "africa.aac" -> R.drawable.logo_africa
    "comercial.aac" -> R.drawable.logo_comercial
    "rfm.aac" -> R.drawable.logo_rfm
    "m80.aac" -> R.drawable.logo_m80
    "m80pt.aac" -> R.drawable.logo_m80pt
    "rr.aac" -> R.drawable.logo_rr
    "tsf.mp3" -> R.drawable.logo_tsf
    "observador.mp3" -> R.drawable.logo_observador
    "smoothj.aac" -> R.drawable.logo_smoothj
    "odemira.aac" -> R.drawable.logo_odemira
    "cidade.aac" -> R.drawable.logo_cidade
    "mega.aac" -> R.drawable.logo_mega
    "sesimbra.mp3" -> R.drawable.logo_sesimbra
    else -> R.drawable.ondas
}
