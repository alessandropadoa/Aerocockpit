package com.local.aerocockpit

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.app.TimePickerDialog
import java.util.Calendar
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.BitmapFactory
import android.widget.ImageView
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.widget.FrameLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.google.android.ump.ConsentInformation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos

class MainActivity : Activity(), LocationListener, SensorEventListener {
    private val bg = Color.rgb(8, 17, 29)
    private val panel = Color.rgb(19, 34, 51)
    private val blue = Color.rgb(66, 184, 244)
    private val green = Color.rgb(70, 220, 160)
    private val white = Color.WHITE
    private val muted = Color.rgb(158, 177, 196)
    private lateinit var root: LinearLayout
    private lateinit var adContainer: FrameLayout
    private var bannerAdView: AdView? = null
    private var adStatusView: TextView? = null
    private var adsInitialized = false
    private var adsStartRequested = false
    private var adsDisabledBySecret = false
    private var logoRapidTapCount = 0
    private var lastLogoTapAt = 0L
    private lateinit var consentInformation: ConsentInformation
    private lateinit var privacyOptionsButton: TextView
    private lateinit var content: LinearLayout
    private lateinit var menuPanel: GridLayout
    private lateinit var homeScroll: ScrollView
    private lateinit var sectionScroll: ScrollView
    private var selectedTab = 0
    private var isHome = true
    private val uiHandler = Handler(Looper.getMainLooper())
    private var stopwatchRunning = false
    private var stopwatchStart = 0L
    private var stopwatchElapsed = 0L
    private var tutorRunning = false
    private var tutorReadout: TextView? = null
    private var clockReadout: TextView? = null
    private var calcExpression = ""
    private lateinit var locationManager: LocationManager
    private lateinit var sensorManager: SensorManager
    private var latest: Location? = null
    private var compassHeading = Float.NaN
    private var altitudeUnit = "ft"
    private var speedUnit = "kt"
    private val unitReadouts = mutableMapOf<String, TextView>()
    private var lastAltitudeM: Double? = null
    private var lastAltitudeTime = 0L
    private var verticalSpeedFpm: Double? = null
    private var tracking = false
    private val history = mutableListOf<String>()
    private val prefs by lazy { getSharedPreferences("aero_local", Context.MODE_PRIVATE) }
    private val airportDb by lazy { AirportDatabase(this) }
    private val readouts = mutableMapOf<String, TextView>()
    private lateinit var coordsReadout: TextView
    private lateinit var compassReadout: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        history.addAll(prefs.getStringSet("track", emptySet())?.toList()?.sorted() ?: emptyList())
        // Prima installazione della logica 2.9.2: riporta gli annunci allo stato attivo
        // una sola volta, evitando che un vecchio flag di test nasconda il banner dopo l'update.
        if (!prefs.getBoolean("ads_toggle_initialized_2_9_2", false)) {
            prefs.edit()
                .putBoolean("ads_disabled_hidden", false)
                .putBoolean("ads_toggle_initialized_2_9_2", true)
                .apply()
        }
        adsDisabledBySecret = prefs.getBoolean("ads_disabled_hidden", false)
        tutorRunning = prefs.getBoolean(TutorTrackingService.KEY_RUNNING, false)
        altitudeUnit = prefs.getString("cockpit_altitude_unit", "ft") ?: "ft"
        speedUnit = prefs.getString("cockpit_speed_unit", "kt") ?: "kt"
        val openTutorFromNotification = intent?.getBooleanExtra(TutorTrackingService.EXTRA_OPEN_TUTOR, false) == true
        selectedTab = if (openTutorFromNotification) 6 else (savedInstanceState?.getInt("selectedTab", 0) ?: 0)
        isHome = if (openTutorFromNotification) false else (savedInstanceState?.getBoolean("isHome", true) ?: true)
        buildShell()
        initializeAds()
        if (isHome) showHomeMenu() else showSelectedTab()
    }


    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(TutorTrackingService.EXTRA_OPEN_TUTOR, false)) {
            selectedTab = 6
            isHome = false
            homeScroll.visibility = View.GONE
            sectionScroll.visibility = View.VISIBLE
            showSelectedTab()
        }
    }

    @Deprecated("Deprecated in Android API 33; retained for compatibility")
    override fun onBackPressed() {
        if (!isHome) {
            showHomeMenu()
        } else {
            super.onBackPressed()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("selectedTab", selectedTab)
        outState.putBoolean("isHome", isHome)
        super.onSaveInstanceState(outState)
    }

    private val sectionTitles = listOf("COCKPIT", "CONVERTER", "CLIMB", "CROSSWIND", "CLOCK", "CALCULATOR", "TUTOR", "COUNTRIES", "PILOT REFERENCE", "AIRPORTS")
    private val sectionIcons = listOf("🛩️", "🔄", "📈", "🌬️", "⏱️", "🧮", "📡", "🌍", "📘", "🛫")

    private fun showHomeMenu() {
        isHome = true
        homeScroll.visibility = View.VISIBLE
        sectionScroll.visibility = View.GONE
    }

    private fun openSection(index: Int) {
        selectedTab = index
        isHome = false
        homeScroll.visibility = View.GONE
        sectionScroll.visibility = View.VISIBLE
        showSelectedTab()
    }

    private fun showSelectedTab() {
        when (selectedTab) {
            0 -> showCockpit(); 1 -> showConverter(); 2 -> showClimb(); 3 -> showCrosswind()
            4 -> showClock(); 5 -> showScientificCalculator(); 6 -> showTutor(); 7 -> showCountries()
            8 -> showPilotReference(); 9 -> showAirportDatabase()
            else -> showPilotReference()
        }
    }

    private fun buildShell() {
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(dp(16), dp(34), dp(16), dp(8)) }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(12), 0, dp(4))
        }
        val brandLogo = ImageView(this).apply {
            setImageResource(R.drawable.aerophone_logo)
            contentDescription = "AeroPhone Cockpit"
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }
        brandLogo.setOnClickListener { handleHiddenAdsGesture() }
        brandLogo.isClickable = true
        brandLogo.isFocusable = true
        header.addView(brandLogo, LinearLayout.LayoutParams(-1, dp(78)))
        header.addView(label("FLIGHT TOOLS  •  OFFLINE", 11f, muted, true))
        root.addView(header)

        menuPanel = GridLayout(this).apply {
            columnCount = 2
            rowCount = 5
            useDefaultMargins = false
            setPadding(0, dp(5), 0, dp(3))
        }
        sectionTitles.forEachIndexed { index, title ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.rgb(13, 34, 52), Color.rgb(5, 19, 32))
                ).apply {
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(1), Color.rgb(0, 153, 205))
                }
                isClickable = true
                isFocusable = true
                setPadding(dp(6), dp(5), dp(6), dp(5))
                setOnClickListener { openSection(index) }
                val iconNames = listOf("cockpit", "converter", "climb", "crosswind", "clock", "calculator", "tutor", "countries", "reference", "airports")
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(resources.getIdentifier("tile_${iconNames[index]}", "drawable", packageName))
                    contentDescription = title
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }, LinearLayout.LayoutParams(dp(40), dp(40)))
                addView(TextView(this@MainActivity).apply {
                    text = title
                    textSize = 10f
                    gravity = Gravity.CENTER
                    setTextColor(white)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding(0, dp(2), 0, 0)
                }, LinearLayout.LayoutParams(-1, -2))
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(72)
                columnSpec = GridLayout.spec(index % 2, 1f)
                rowSpec = GridLayout.spec(index / 2)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            menuPanel.addView(tile, params)
        }
        homeScroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(2), 0, dp(4))
            addView(menuPanel)
        }
        root.addView(homeScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sectionScroll = ScrollView(this).apply {
            isFillViewport = false
            addView(content)
            visibility = View.GONE
        }
        root.addView(sectionScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(label("Dati indicativi da sensori smartphone · non usare come strumenti primari di volo", 10f, muted, false).apply { setPadding(0, dp(5), 0, dp(3)) })
        // Banner AdMob ancorato in basso: slot dedicato, senza sovrapposizioni.
        adContainer = FrameLayout(this).apply {
            setBackgroundColor(bg)
            minimumHeight = dp(50)
            contentDescription = "Area annunci pubblicitari"
        }
        adStatusView = label("Annunci pubblicitari: in attesa del consenso e del caricamento", 9f, muted, false).apply {
            gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), 0)
        }
        adContainer.addView(adStatusView, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        privacyOptionsButton = label("Opzioni privacy", 10f, muted, false).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            isClickable = true
            setOnClickListener {
                UserMessagingPlatform.showPrivacyOptionsForm(this@MainActivity) { _ ->
                    if (consentInformation.canRequestAds()) startAdsSdk()
                }
            }
        }
        root.addView(privacyOptionsButton, LinearLayout.LayoutParams(-1, dp(22)))
        root.addView(adContainer, LinearLayout.LayoutParams(-1, dp(60)))
        setContentView(root)
    }

    private fun handleHiddenAdsGesture() {
        if (!isHome) return
        val now = SystemClock.elapsedRealtime()
        // Quattro tocchi sul logo entro 2,5 secondi: alterna lo stato degli annunci.
        if (now - lastLogoTapAt > 2500L) logoRapidTapCount = 0
        lastLogoTapAt = now
        logoRapidTapCount++
        if (logoRapidTapCount >= 4) {
            logoRapidTapCount = 0
            adsDisabledBySecret = !adsDisabledBySecret
            prefs.edit().putBoolean("ads_disabled_hidden", adsDisabledBySecret).apply()
            if (adsDisabledBySecret) {
                bannerAdView?.destroy()
                bannerAdView = null
                adContainer.removeAllViews()
                adContainer.visibility = View.GONE
                privacyOptionsButton.visibility = View.GONE
                Toast.makeText(this, "Pubblicità disattivata su questo dispositivo", Toast.LENGTH_LONG).show()
            } else {
                adContainer.visibility = View.VISIBLE
                adContainer.removeAllViews()
                adStatusView?.text = "Annunci riattivati: caricamento in corso…"
                adStatusView?.let { adContainer.addView(it, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)) }
                adsStartRequested = false
                if (adsInitialized) loadAdaptiveBanner() else initializeAds()
                Toast.makeText(this, "Pubblicità riattivata", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun initializeAds() {
        if (adsDisabledBySecret || isFinishing || isDestroyed) return
        adContainer.visibility = View.VISIBLE
        adStatusView?.text = "Annunci pubblicitari: verifica del consenso…"
        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val params = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this,
            params,
            {
                privacyOptionsButton.visibility =
                    if (consentInformation.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED) View.VISIBLE else View.GONE
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { formError ->
                    if (consentInformation.canRequestAds()) {
                        startAdsSdk()
                    } else {
                        adStatusView?.text = if (formError != null)
                            "Annunci non caricati: consenso non disponibile (${formError.message})."
                        else "Annunci non disponibili: completa la scelta privacy."
                    }
                }
            },
            { requestError ->
                // UMP conserva le scelte precedenti; se non è possibile richiedere annunci,
                // mostriamo il motivo invece di lasciare uno spazio vuoto.
                if (consentInformation.canRequestAds()) startAdsSdk()
                else adStatusView?.text = "Annunci non caricati: ${requestError.message}"
            }
        )
    }

    private fun startAdsSdk() {
        if (adsDisabledBySecret || adsStartRequested || isFinishing || isDestroyed) return
        adsStartRequested = true
        adStatusView?.text = "Annunci pubblicitari: inizializzazione Google…"
        MobileAds.initialize(applicationContext) {
            runOnUiThread {
                adsInitialized = true
                loadAdaptiveBanner()
            }
        }
    }

    private fun loadAdaptiveBanner() {
        if (adsDisabledBySecret || !adsInitialized || isFinishing || isDestroyed || bannerAdView != null) return
        adContainer.visibility = View.VISIBLE
        adContainer.post {
            if (isFinishing || isDestroyed || bannerAdView != null || adsDisabledBySecret) return@post
            val density = resources.displayMetrics.density
            val widthDp = (adContainer.width / density).toInt().coerceAtLeast(1)
            val adView = AdView(this)
            adView.adUnitId = "ca-app-pub-4373939767836308/7109289971"
            adView.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, widthDp))
            adView.adListener = object : AdListener() {
                override fun onAdLoaded() {
                    adStatusView?.let { adContainer.removeView(it) }
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    bannerAdView = null
                    adContainer.removeView(adView)
                    adView.destroy()
                    adStatusView?.text = "Annunci non disponibili (${error.code}): ${error.message}"
                    adStatusView?.let {
                        if (it.parent == null) adContainer.addView(it, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
                    }
                }
            }
            bannerAdView = adView
            adContainer.removeAllViews()
            adStatusView?.text = "Annunci pubblicitari: richiesta inviata a Google…"
            adContainer.addView(adView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
            adContainer.addView(adStatusView, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            adView.loadAd(AdRequest.Builder().build())
        }
    }

    override fun onDestroy() {
        bannerAdView?.destroy()
        bannerAdView = null
        super.onDestroy()
    }

    private fun reset(title: String) {
        content.removeAllViews()
        readouts.clear()
        unitReadouts.clear()
        content.addView(label(title, 19f, white, true).apply { setPadding(0, dp(4), 0, dp(5)) })
        val homeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val homeButton = Button(this).apply {
            text = "⌂  HOME"
            textSize = 12f
            isAllCaps = false
            setTextColor(white)
            setBackgroundColor(Color.rgb(20, 75, 105))
            setOnClickListener { showHomeMenu() }
        }
        homeRow.addView(homeButton, LinearLayout.LayoutParams(dp(112), dp(42)))
        content.addView(homeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }


    private data class CountryEntry(val code:String,val name:String,val capital:String,val flag:String,val population:String,val area:String)


    private fun showPilotReference() {
        reset("PILOT REFERENCE")
        content.addView(label("EASA / ICAO • consultazione e supporto alla pianificazione",12f,muted,false))
        val sections = listOf("SQUAWK CODES","HOLDING – ICAO PANS-OPS","LIVE METAR / TAF")
        sections.forEach { section ->
            content.addView(label(section,16f,blue,true).apply { setPadding(0,dp(16),0,dp(8)) })
            when(section) {
                "SQUAWK CODES" -> {
                    val codes=listOf(
                        "7000" to "VFR / codice conspicuity in Europa quando non si riceve ATS, salvo diversa istruzione",
                        "7500" to "Interferenza illecita",
                        "7600" to "Avaria comunicazioni radio",
                        "7700" to "Emergenza generale",
                        "2000" to "Codice in assenza di istruzioni ATS, secondo regole/accordi applicabili"
                    )
                    codes.forEach { (code,desc) ->
                        val row=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(panel) }
                        row.addView(label(code,17f,green,true)); row.addView(label(desc,12f,white,false))
                        content.addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(5) })
                    }
                }
                "HOLDING – ICAO PANS-OPS" -> {
                    content.addView(label("Velocità massime IAS (aeroplani, condizioni normali):",12f,white,true))
                    listOf("Fino a 14 000 ft: 230 kt","Oltre 14 000 ft fino a 20 000 ft: 240 kt","Oltre 20 000 ft fino a 34 000 ft: 265 kt","Oltre 34 000 ft: Mach 0.83").forEach { content.addView(label("• $it",12f,muted,false)) }
                    content.addView(label("Virate: 25° bank oppure 3°/s, scegliendo il minore. Holding standard: virate a destra; non standard se pubblicato/istruito. Timing outbound normalmente 1 min fino a 14 000 ft e 1,5 min sopra 14 000 ft, salvo procedure diverse. Applicare correzioni per vento e seguire sempre la carta/procedura pubblicata.",12f,white,false).apply { setPadding(0,dp(8),0,dp(8)) })
                    content.addView(label("Entry: direct, parallel o teardrop. La lunghezza/tempo outbound può essere definita dalla procedura, da DME o da RNAV: non sostituire i dati pubblicati con valori standard.",11f,muted,false))
                }
                else -> {
                    content.addView(label("Fonte dati live: NOAA Aviation Weather Center. Inserisci il codice ICAO dell'aeroporto (es. LIRF).",12f,muted,false))
                    val icao=EditText(this).apply { hint="ICAO airport code (es. LIRF)"; setSingleLine(true); setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel); setPadding(dp(12),dp(8),dp(12),dp(8)); filters=arrayOf(android.text.InputFilter.LengthFilter(4)) }
                    content.addView(icao,LinearLayout.LayoutParams(-1,dp(48)).apply { topMargin=dp(8) })
                    val fetch=Button(this).apply { text="FETCH METAR + TAF" }
                    content.addView(fetch,LinearLayout.LayoutParams(-1,dp(46)).apply { topMargin=dp(8) })
                    val output=label("Inserisci un codice ICAO e richiedi i bollettini.",12f,white,false)
                    output.setPadding(dp(10),dp(10),dp(10),dp(10)); output.setBackgroundColor(panel)
                    content.addView(output,LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
                    fetch.setOnClickListener {
                        val code=icao.text.toString().trim().uppercase(Locale.ROOT)
                        if(!code.matches(Regex("[A-Z]{4}"))) { output.text="Inserisci un codice ICAO valido di 4 lettere."; return@setOnClickListener }
                        fetch.isEnabled=false; output.text="Caricamento METAR e TAF per $code…"
                        Thread {
                            try {
                                fun get(path:String):String {
                                    val url=java.net.URL("https://aviationweather.gov/api/data/$path?ids=$code&format=raw")
                                    val conn=url.openConnection() as java.net.HttpURLConnection
                                    conn.connectTimeout=10000; conn.readTimeout=10000
                                    return try { conn.inputStream.bufferedReader().use { it.readText() }.ifBlank { "Nessun dato disponibile" } } finally { conn.disconnect() }
                                }
                                val metar=get("metar"); val taf=get("taf")
                                runOnUiThread { output.text="METAR\n$metar\n\nTAF\n$taf\n\nVerifica validità, orari UTC, trend e NOTAM. Il bollettino non determina da solo l'idoneità dell'aeroporto."; fetch.isEnabled=true }
                            } catch(e:Exception) {
                                runOnUiThread { output.text="Errore nel recupero live: ${e.message ?: "connessione non disponibile"}"; fetch.isEnabled=true }
                            }
                        }.start()
                    }
                    content.addView(label("Valutazione EASA: le planning minima dipendono dal tipo di operazione (CAT/NCC/NCO), approccio, equipaggiamento, procedure dell'operatore e aeromobile. La scheda mostra i bollettini grezzi, non approva automaticamente destinazione o alternate.",11f,muted,false).apply { setPadding(0,dp(10),0,dp(10)) })
                }
            }
        }
        content.addView(label("Riferimenti: SERA.13005; EASA Air OPS Part-CAT / NCC / NCO; ICAO Doc 8168 PANS-OPS Vol I. Le procedure e i limiti pubblicati per la specifica operazione prevalgono su questa sintesi.",10f,muted,false).apply { setPadding(0,dp(14),0,dp(16)) })
    }


    private fun profileField(key: String, hintText: String, inputType: Int = android.text.InputType.TYPE_CLASS_TEXT): EditText {
        return EditText(this).apply {
            hint = hintText
            setText(prefs.getString("aircraft_$key", ""))
            this.inputType = inputType
            setSingleLine(true)
            setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) }
        }
    }

    private fun showAircraftProfile() {
        reset("AIRCRAFT PROFILE · P.180 AVANTI II")
        content.addView(label("Configurazione selezionata: PT6A-66B · Supplement 15 Rev. 4 (09 Mar 2015)", 12f, green, true))
        content.addView(label("Inserimento manuale: i campi non vengono precompilati con dati presunti. Salva il profilo sul dispositivo.", 11f, muted, false).apply { setPadding(0, dp(7), 0, dp(12)) })
        val fields = listOf(
            Triple("registration", "Registration / matricola", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("callsign", "Call sign", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("icao_type", "ICAO aircraft type designator", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("operator", "Operator", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("wake", "Wake turbulence category", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("pbn", "PBN (es. PBN/A1B1...)", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("equipment", "COM / NAV / approach equipment", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("surveillance", "Surveillance equipment (SSR / ADS-B)", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("cruise_speed", "Cruise speed (kt)", android.text.InputType.TYPE_CLASS_NUMBER),
            Triple("max_speed", "Maximum speed (kt)", android.text.InputType.TYPE_CLASS_NUMBER),
            Triple("max_roc", "Maximum rate of climb (ft/min)", android.text.InputType.TYPE_CLASS_NUMBER),
            Triple("service_ceiling", "Service ceiling (ft)", android.text.InputType.TYPE_CLASS_NUMBER),
            Triple("mtow", "Maximum takeoff weight (unit as AFM)", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL),
            Triple("mlw", "Maximum landing weight (unit as AFM)", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL),
            Triple("basic_weight", "Basic empty weight (unit as W&B)", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL),
            Triple("fuel_capacity", "Usable fuel capacity (unit)", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL),
            Triple("endurance", "Endurance (hh:mm or notes)", android.text.InputType.TYPE_CLASS_TEXT),
            Triple("notes", "Aircraft configuration / AFM supplements / notes", android.text.InputType.TYPE_CLASS_TEXT)
        )
        val edits = mutableMapOf<String, EditText>()
        fields.forEach { (key, hint, type) ->
            content.addView(label(hint, 11f, muted, true).apply { setPadding(0, dp(5), 0, dp(3)) })
            val e = profileField(key, hint, type)
            edits[key] = e
            content.addView(e)
        }
        val save = Button(this).apply { text = "SAVE AIRCRAFT PROFILE"; setOnClickListener {
            val editor = prefs.edit()
            edits.forEach { (key, edit) -> editor.putString("aircraft_$key", edit.text.toString().trim()) }
            editor.putString("aircraft_engine", "PT6A-66B")
            editor.putString("aircraft_model", "P.180 AVANTI II")
            editor.apply()
            Toast.makeText(this@MainActivity, "Profilo aeromobile salvato", Toast.LENGTH_SHORT).show()
        } }
        content.addView(save, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        content.addView(label("Nota: PBN, equipment, velocità e pesi sono dati dichiarativi inseriti dall'utente. Verificarli su AFM, POH, W&B e documentazione dell'esemplare.", 10f, muted, false).apply { setPadding(0, dp(12), 0, dp(10)) })
    }

    private fun showPerformanceCalculator() {
        reset("AIRCRAFT PERFORMANCE · PT6A-66B")
        content.addView(label("P.180 Avanti II · AFM Supplement 15 Rev. 4 · PT6A-66B · curve digitalizzate", 12f, green, true))
        content.addView(label("Seleziona i valori dagli elenchi. Gli intervalli sono quelli delle curve AFM digitalizzate, non limiti operativi generali dell'aeromobile. Nessuna estrapolazione.", 11f, muted, false).apply { setPadding(0, dp(7), 0, dp(12)) })

        fun section(title: String) {
            content.addView(label(title, 15f, blue, true).apply { setPadding(0, dp(14), 0, dp(7)) })
        }
        fun savedDropdown(key: String, values: List<String>, defaultValue: String): Spinner {
            val selected = prefs.getString("perf_sel_$key", defaultValue) ?: defaultValue
            val sp = spinner(values, selected) { value -> prefs.edit().putString("perf_sel_$key", value).apply() }
            content.addView(sp, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(6) })
            return sp
        }
        fun heading(text: String) {
            content.addView(label(text, 11f, muted, true).apply { setPadding(0, dp(5), 0, dp(2)) })
        }
        fun numberOptions(from: Int, to: Int, step: Int): List<String> = (from..to step step).map { it.toString() }

        section("MAXIMUM TAKEOFF WEIGHT · AFM FIGURE 5/1")
        content.addView(label("Questa figura usa SAT 20–40 °C come asse del grafico e Pressure Altitude 0–12,000 ft. Il campo SAT qui sotto accetta temperature reali più ampie; il calcolo restituisce un risultato solo se la SAT corretta ricade nel grafico.", 11f, muted, false))
        heading("PRESSURE ALTITUDE · ft · incrementi 1,000 ft")
        val pa = savedDropdown("mtow_pa", numberOptions(0, 12000, 1000), "1000")
        heading("STATIC AIR TEMPERATURE · °C · incrementi 2 °C")
        val mtowSatValues = ( -40..40 step 2).map { it.toString() }
        val mtowSat = savedDropdown("mtow_sat", mtowSatValues, "20")
        val icing = CheckBox(this).apply {
            text = "ICING CONDITIONS PRESENT · AFM correction +22 °C"
            setTextColor(Color.rgb(255, 190, 90)); textSize = 12f
            isChecked = prefs.getBoolean("perf_icing", false)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("perf_icing", checked).apply() }
        }
        content.addView(icing)
        val mtowResult = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(panel) }
        val savedMtow = prefs.getString("perf_result_mtow", null)
        mtowResult.addView(label(savedMtow ?: "Nessun calcolo eseguito.", 12f, if (savedMtow == null) muted else white, false))
        content.addView(Button(this).apply {
            text = "CALCULATE MAX TAKEOFF WEIGHT"
            setOnClickListener {
                val pressureAltitude = pa.selectedItem.toString().toDouble()
                val actualSat = mtowSat.selectedItem.toString().toDouble()
                val chartSat = actualSat + if (icing.isChecked) 22.0 else 0.0
                val resultText = try {
                    val result = AfmInterpolationEngine(this@MainActivity).evaluate("max_takeoff_weight_flaps_mid_gear_down", pressureAltitude, chartSat)
                    if (result == null) {
                        "Nessun risultato: SAT grafico ${"%.0f".format(Locale.US, chartSat)} °C o PA ${pressureAltitude.toInt()} ft fuori dal dominio della Figura 5/1 (SAT grafico 20–40 °C; PA 0–12,000 ft). La SAT 20–40 °C è il campo della sola figura, non un limite operativo generale."
                    } else {
                        "MAX TAKEOFF WEIGHT · FIG. 5/1\n${"%.0f".format(Locale.US, result.value)} lb\n\nPA: ${pressureAltitude.toInt()} ft · SAT reale: ${actualSat.toInt()} °C · SAT inserita nel grafico: ${chartSat.toInt()} °C${if (icing.isChecked) " (+22 °C AFM icing correction)" else ""}\nFlaps MID · Landing Gear DOWN\nFonte: ${result.figure} · AFM PDF p.${result.pdfPage}\n\nDato digitalizzato e interpolato: verificare sempre il valore sul grafico AFM originale."
                    }
                } catch (e: Exception) { "Errore nel calcolo: ${e.message}" }
                prefs.edit().putString("perf_result_mtow", resultText).apply()
                mtowResult.removeAllViews(); mtowResult.addView(label(resultText, 12f, white, false))
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        content.addView(mtowResult, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        section("OEI SERVICE CEILING · AFM FIGURE 25")
        content.addView(label("Calcolo separato: questa figura usa il peso come famiglia di curve e la SAT come asse X. Non riutilizza la SAT della Figura 5/1. Il dominio comune delle curve digitalizzate è circa −55 °C / +22 °C e 11,550–12,100 lb.", 11f, muted, false))
        heading("AIRCRAFT WEIGHT · lb · incrementi 250 lb")
        val weightValues = listOf("11550", "11800", "12050", "12100")
        val weight = savedDropdown("oei_weight", weightValues, "12100")
        heading("STATIC AIR TEMPERATURE · °C · incrementi 2 °C")
        val oeiSatValues = ( -54..22 step 2).map { it.toString() }
        val oeiSat = savedDropdown("oei_sat", oeiSatValues, "-16")
        val oeiResult = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(panel) }
        val savedOei = prefs.getString("perf_result_oei", null)
        oeiResult.addView(label(savedOei ?: "Nessun calcolo eseguito.", 12f, if (savedOei == null) muted else white, false))
        content.addView(Button(this).apply {
            text = "CALCULATE OEI SERVICE CEILING"
            setOnClickListener {
                val selectedWeight = weight.selectedItem.toString().toDouble()
                val selectedSat = oeiSat.selectedItem.toString().toDouble()
                val resultText = try {
                    val result = AfmInterpolationEngine(this@MainActivity).evaluate("oei_service_ceiling_flaps_retracted", selectedSat, selectedWeight)
                    if (result == null) {
                        "Nessun risultato: peso o SAT fuori dal dominio comune delle curve digitalizzate. La Figura 25 copre 11,550–12,100 lb; per pesi inferiori l'AFM rimanda alla Figura 5-33 dell'AFM base."
                    } else {
                        "OEI SERVICE CEILING · FIG. 25\n${"%.0f".format(Locale.US, result.value)} ft PA\n\nPeso: ${selectedWeight.toInt()} lb · SAT: ${selectedSat.toInt()} °C · Flaps retracted\nFonte: ${result.figure} · AFM PDF p.${result.pdfPage}\n\nDato digitalizzato e interpolato: verificare sempre sul grafico AFM originale."
                    }
                } catch (e: Exception) { "Errore nel calcolo: ${e.message}" }
                prefs.edit().putString("perf_result_oei", resultText).apply()
                oeiResult.removeAllViews(); oeiResult.addView(label(resultText, 12f, white, false))
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        content.addView(oeiResult, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        section("AFM REFERENCES · ICING")
        val icingNotes = listOf(
            "Figura 5/1: in condizioni di icing, aggiungere +22 °C alla SAT prima di entrare nel grafico del maximum takeoff weight.",
            "Il grafico della Figura 5/1 mostra SAT 20–40 °C. Questo è il dominio di quella specifica figura, non l'intero inviluppo SAT dell'aeromobile.",
            "Le altre correzioni icing (landing distance, climb, balked landing, limitations e procedure) restano riferimenti AFM separati e non vengono applicate automaticamente a curve non digitalizzate.",
            "Le prestazioni mostrate sono supporto di consultazione basato su curve digitalizzate, non sostituiscono AFM, POH, W&B, procedure dell'operatore o valutazione del pilota."
        )
        icingNotes.forEach { note -> content.addView(label("• $note", 11f, if (note.startsWith("Figura 5/1")) Color.rgb(255,190,90) else white, false).apply { setPadding(0, dp(5), 0, dp(5)) }) }
    }

    private fun showCountries() {
        reset("COUNTRIES & TERRITORIES")
        content.addView(label("Database mondiale • Stati e territori • dati offline",12f,muted,false))
        val entries=assets.open("countries.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { line ->
                val p=line.split("\t")
                if(p.size>=6) CountryEntry(p[0],p[1],p[2],p[3],p[4],p[5]) else null
            }.toList()
        }
        val search=EditText(this).apply {
            hint="Cerca paese, territorio, capitale o codice ISO"
            setHintTextColor(muted); setTextColor(white); textSize=14f
            setSingleLine(true); setPadding(dp(12),dp(10),dp(12),dp(10)); setBackgroundColor(panel)
        }
        content.addView(search,LinearLayout.LayoutParams(-1,dp(50)).apply { topMargin=dp(12); bottomMargin=dp(8) })
        val count=label("${entries.size} entità",11f,muted,false); content.addView(count)
        val results=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }; content.addView(results)
        fun render(query:String) {
            results.removeAllViews()
            val q=query.trim().lowercase(Locale.ROOT)
            val filtered=if(q.isEmpty()) entries else entries.filter {
                it.name.lowercase(Locale.ROOT).contains(q) || it.capital.lowercase(Locale.ROOT).contains(q) || it.code.lowercase(Locale.ROOT)==q
            }
            count.text="${filtered.size} / ${entries.size} entità"
            filtered.forEach { item ->
                val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(dp(12),dp(10),dp(12),dp(10)); setBackgroundColor(panel) }
                row.addView(label(item.flag,26f,white,false),LinearLayout.LayoutParams(dp(48),-2))
                val details=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
                details.addView(label(item.name,15f,white,true))
                details.addView(label("Capitale / centro amministrativo: ${item.capital}",11f,muted,false))
                val pop=item.population.toLongOrNull()?.let { "%,d".format(Locale.ITALY,it) } ?: "Dato non disponibile"
                val area=item.area.toDoubleOrNull()?.let { "%,.0f km²".format(Locale.ITALY,it) } ?: "Dato non disponibile"
                details.addView(label("Popolazione: $pop  •  Superficie: $area",11f,muted,false))
                details.addView(label("ISO: ${item.code}",10f,blue,true))
                row.addView(details,LinearLayout.LayoutParams(0,-2,1f))
                results.addView(row,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(5) })
            }
            if(filtered.isEmpty()) results.addView(label("Nessun risultato",13f,muted,false))
        }
        search.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){render(s?.toString() ?: "")}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        render("")
        content.addView(label("Popolazione e superficie sono valori di riferimento e possono riferirsi ad anni o definizioni statistiche differenti. Per territori senza dati autonomi, il campo resta non disponibile.",10f,muted,false).apply { setPadding(0,dp(12),0,dp(16)) })
    }

    private fun showAirportDatabase() {
        reset("AIRPORT DATABASE")
        content.addView(label("DATABASE MONDIALE · AEROPORTI · AVIOSUPERFICI · PISTE MINORI", 11f, muted, true))
        content.addView(label("Ricerca offline dopo il primo download. Include anche strutture minori e record chiusi, quando presenti nella fonte.", 11f, muted, false).apply { setPadding(0, dp(5), 0, dp(8)) })
        val initialAirports = airportDb.airportCount()
        val initialRunways = airportDb.runwayCount()
        val initialStamp = if (initialAirports == 0) "Non ancora scaricato" else airportDb.lastUpdated(this)
        val status = label("Database: $initialAirports aeroporti · $initialRunways piste\nAggiornamento: $initialStamp", 11f, green, false)
        status.setPadding(dp(10), dp(10), dp(10), dp(10)); status.setBackgroundColor(panel)
        content.addView(status)
        val update = Button(this).apply { text = "SCARICA / AGGIORNA DATABASE"; isAllCaps = false }
        content.addView(update, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        val search = EditText(this).apply {
            hint = "ICAO, IATA, nome aeroporto, località…"
            setHintTextColor(muted); setTextColor(white); textSize = 14f; setSingleLine(true)
            setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(panel)
        }
        content.addView(search, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(4); bottomMargin = dp(8) })
        val count = label("", 11f, muted, false); content.addView(count)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(results)
        fun render(query: String) {
            results.removeAllViews()
            val list = airportDb.search(query, 100)
            count.text = if (query.isBlank()) "Primi ${list.size} risultati · digita per cercare" else "${list.size} risultati (massimo 100)"
            list.forEach { airport ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(panel); isClickable = true; isFocusable = true }
                row.addView(label("${airport.ident}  ${airport.iata.takeIf { it.isNotBlank() }?.let { "· $it" } ?: ""}", 15f, blue, true))
                row.addView(label(airport.name, 14f, white, true).apply { setPadding(0, dp(3), 0, 0) })
                val place = listOf(airport.municipality, airport.country).filter { it.isNotBlank() }.joinToString(" · ")
                val elev = airport.elevation?.let { "${it.toInt()} ft" } ?: "quota n/d"
                row.addView(label("${airport.type.replace('_',' ')} · $place · $elev", 11f, muted, false).apply { setPadding(0, dp(3), 0, 0) })
                row.setOnClickListener { showAirportDetails(airport) }
                results.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
            if (list.isEmpty()) results.addView(label(if (airportDb.airportCount() == 0) "Database non ancora scaricato. Premi SCARICA / AGGIORNA DATABASE." else "Nessun aeroporto trovato.", 12f, muted, false).apply { setPadding(0, dp(12), 0, dp(12)) })
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { render(s?.toString() ?: "") }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        update.setOnClickListener {
            update.isEnabled = false
            status.text = "Connessione e aggiornamento in corso…"
            Thread {
                try {
                    airportDb.refresh { message -> runOnUiThread { status.text = message } }
                    val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).format(Date())
                    getSharedPreferences("airport_db", Context.MODE_PRIVATE).edit().putString("updated", stamp).apply()
                    runOnUiThread {
                        status.text = "Database aggiornato\n${airportDb.airportCount()} aeroporti · ${airportDb.runwayCount()} piste\n$stamp"
                        update.isEnabled = true; render(search.text.toString())
                    }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "Aggiornamento non riuscito: ${e.message ?: "errore di rete"}. I dati già scaricati restano disponibili."; update.isEnabled = true }
                }
            }.start()
        }
        render("")
        content.addView(label("Orientamento: la fonte fornisce l'orientamento VERO (°T) quando disponibile. L'orientamento MAGNETICO è indicato come non disponibile se non fornito: non viene inventato né stimato. Le designazioni pista (es. 09/27) sono riportate come pubblicate dalla fonte.\n\nFonte: OurAirports · dati pubblici aggiornati periodicamente. Dati comunitari non certificati e non garantiti: NON usare per navigazione, pianificazione operativa o decisioni di sicurezza. Verificare sempre AIP, carte e NOTAM ufficiali.", 10f, muted, false).apply { setPadding(0, dp(14), 0, dp(18)) })
    }

    private fun showAirportDetails(airport: AirportDatabase.Airport) {
        val runways = airportDb.runways(airport.ident)
        val elev = airport.elevation?.let { "%.0f ft / %.0f m".format(Locale.US, it, it * 0.3048) } ?: "Non disponibile"
        val lines = StringBuilder()
        lines.append("${airport.name}\n")
        lines.append("ICAO / ident: ${airport.ident}\nIATA: ${airport.iata.ifBlank { "Non assegnato" }}\n")
        lines.append("Tipo: ${airport.type}\nPaese: ${airport.country}\nLocalità: ${airport.municipality}\nQuota aeroporto: $elev\n")
        lines.append("Coordinate: ${airport.latitude?.let { "%.5f".format(Locale.US,it) } ?: "n/d"}, ${airport.longitude?.let { "%.5f".format(Locale.US,it) } ?: "n/d"}\n")
        lines.append("Servizio di linea: ${airport.scheduled.ifBlank { "n/d" }} · Chiuso: ${airport.closed.ifBlank { "n/d" }}\n\nPISTE / SUPERFICI\n")
        if (runways.isEmpty()) lines.append("Nessuna pista registrata nella fonte.\n")
        runways.forEachIndexed { index, r ->
            val len = r.length?.let { "%.0f ft / %.0f m".format(Locale.US,it,it*0.3048) } ?: "lunghezza n/d"
            val wid = r.width?.let { "%.0f ft / %.0f m".format(Locale.US,it,it*0.3048) } ?: "larghezza n/d"
            lines.append("${index+1}. ${r.lowEnd.ifBlank { "—" }} / ${r.highEnd.ifBlank { "—" }} · $len · $wid\n")
            lines.append("   Superficie: ${r.surface.ifBlank { "n/d" }} · Illuminata: ${r.lighted.ifBlank { "n/d" }} · Chiusa: ${r.closed.ifBlank { "n/d" }}\n")
            val low = r.lowTrue?.let { "%.1f°T".format(Locale.US,it) } ?: "n/d"
            val high = r.highTrue?.let { "%.1f°T".format(Locale.US,it) } ?: "n/d"
            lines.append("   Orientamento vero: $low / $high · Magnetico: non disponibile nella fonte\n")
        }
        android.app.AlertDialog.Builder(this).setTitle(airport.ident).setMessage(lines.toString()).setPositiveButton("CHIUDI", null).show()
    }

    private fun showCockpit() {
        reset("COCKPIT / LIVE DATA")
        val units = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        units.addView(label("QUOTA", 12f, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        units.addView(unitSelector(listOf("ft", "m"), altitudeUnit) {
            altitudeUnit = it
            prefs.edit().putString("cockpit_altitude_unit", it).apply()
            refreshCockpitUnits()
        }, LinearLayout.LayoutParams(dp(82), dp(44)))
        units.addView(label("VELOCITÀ", 12f, muted, true).apply { setPadding(dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        units.addView(unitSelector(listOf("kt", "km/h", "mph"), speedUnit) {
            speedUnit = it
            prefs.edit().putString("cockpit_speed_unit", it).apply()
            refreshCockpitUnits()
        }, LinearLayout.LayoutParams(dp(100), dp(44)))
        content.addView(units)
        val loc = latest
        val altitude = loc?.altitude?.let { if (altitudeUnit == "ft") it * 3.28084 else it }
        val speedMps = loc?.speed?.toDouble()
        val speed = speedMps?.let { when (speedUnit) { "kt" -> it * 1.943844; "mph" -> it * 2.236936; else -> it * 3.6 } }
        val bearing = loc?.bearing?.takeIf { loc.hasBearing() }?.toDouble()
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(metric("ALTITUDE", altitude?.let { fmt(it) } ?: "—", altitudeUnit.uppercase()), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginEnd = dp(6) })
        row1.addView(metric("GROUND SPEED", speed?.let { fmt(it) } ?: "—", speedUnit.uppercase()), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginStart = dp(6) })
        grid.addView(row1)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(metric("GPS TRACK", bearing?.let { "%03d°".format(it.roundToInt().mod(360)) } ?: "—", "TRACCIA GPS"), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginEnd = dp(6); topMargin = dp(10) })
        val verticalSpeed = verticalSpeedFpm?.let { if (altitudeUnit == "ft") it else it * 0.3048 }
        val verticalSpeedLabel = if (altitudeUnit == "ft") "FT/MIN · GPS" else "M/MIN · GPS"
        row2.addView(metric("VERTICAL SPEED", verticalSpeed?.let { fmt(it) } ?: "—", verticalSpeedLabel), LinearLayout.LayoutParams(0, dp(112), 1f).apply { marginStart = dp(6); topMargin = dp(10) })
        grid.addView(row2)
        content.addView(grid)
        val compass = metric("COMPASS / MAGNETIC SENSOR", if (compassHeading.isNaN()) "—" else "%03d°".format(compassHeading.roundToInt().mod(360)), "DIREZIONE TELEFONO")
        compassReadout = readouts["COMPASS / MAGNETIC SENSOR"]!!
        val lp = LinearLayout.LayoutParams(-1, dp(94)); lp.topMargin = dp(10); content.addView(compass, lp)
        val coords = loc?.let { "${"%.6f".format(Locale.US, it.latitude)}  ${"%.6f".format(Locale.US, it.longitude)}" } ?: "In attesa del fix GPS"
        coordsReadout = label(coords + "\n" + (loc?.let { "Accuratezza ±${fmt(it.accuracy.toDouble())} m  ·  ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it.time))}" } ?: "Attiva il GPS e concedi il permesso"), 14f, white, false)
        val gpsCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(12)); setBackgroundColor(panel); addView(label("POSIZIONE GPS", 10f, blue, true)); addView(coordsReadout.apply { setPadding(0, dp(5), 0, 0) }) }
        content.addView(gpsCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        content.addView(label("Aggiornamento GPS automatico quando la schermata è aperta.", 11f, muted, false).apply { setPadding(0, dp(10), 0, 0) })
        requestGps()
    }

    private fun updateDashboard() {
        val loc = latest
        val alt = loc?.takeIf { it.hasAltitude() }?.altitude?.let { if (altitudeUnit == "ft") it * 3.28084 else it }
        val spd = loc?.takeIf { it.hasSpeed() }?.speed?.toDouble()?.let { when (speedUnit) { "kt" -> it * 1.943844; "mph" -> it * 2.236936; else -> it * 3.6 } }
        readouts["ALTITUDE"]?.text = alt?.let { fmt(it) } ?: "—"
        readouts["GROUND SPEED"]?.text = spd?.let { fmt(it) } ?: "—"
        readouts["GPS TRACK"]?.text = loc?.takeIf { it.hasBearing() }?.bearing?.let { "%03d°".format(it.roundToInt().mod(360)) } ?: "—"
        val vs = verticalSpeedFpm?.let { if (altitudeUnit == "ft") it else it * 0.3048 }
        readouts["VERTICAL SPEED"]?.text = vs?.let { fmt(it) } ?: "—"
        unitReadouts["ALTITUDE"]?.text = altitudeUnit.uppercase()
        unitReadouts["GROUND SPEED"]?.text = speedUnit.uppercase()
        unitReadouts["VERTICAL SPEED"]?.text = if (altitudeUnit == "ft") "FT/MIN · GPS" else "M/MIN · GPS"
        if (::coordsReadout.isInitialized) coordsReadout.text = loc?.let { "${"%.6f".format(Locale.US, it.latitude)}  ${"%.6f".format(Locale.US, it.longitude)}\nAccuratezza ±${fmt(it.accuracy.toDouble())} m  ·  ${SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it.time))}" } ?: "In attesa del fix GPS"
    }

    private fun refreshCockpitUnits() {
        val loc = latest
        val altitude = loc?.takeIf { it.hasAltitude() }?.altitude?.let {
            if (altitudeUnit == "ft") it * 3.28084 else it
        }
        val speed = loc?.takeIf { it.hasSpeed() }?.speed?.toDouble()?.let {
            when (speedUnit) {
                "kt" -> it * 1.943844
                "mph" -> it * 2.236936
                else -> it * 3.6
            }
        }
        val verticalSpeed = verticalSpeedFpm?.let {
            if (altitudeUnit == "ft") it else it * 0.3048
        }
        readouts["ALTITUDE"]?.text = altitude?.let { fmt(it) } ?: "—"
        readouts["GROUND SPEED"]?.text = speed?.let { fmt(it) } ?: "—"
        readouts["VERTICAL SPEED"]?.text = verticalSpeed?.let { fmt(it) } ?: "—"
        unitReadouts["ALTITUDE"]?.text = altitudeUnit.uppercase()
        unitReadouts["GROUND SPEED"]?.text = speedUnit.uppercase()
        unitReadouts["VERTICAL SPEED"]?.text = if (altitudeUnit == "ft") "FT/MIN · GPS" else "M/MIN · GPS"
    }

    private fun requestGps() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 41); return
        }
        try {
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { onLocationChanged(it) }
            } else {
                Toast.makeText(this, "Attiva il GPS nelle impostazioni del telefono", Toast.LENGTH_LONG).show()
            }
        } catch (e: SecurityException) { }
        sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    override fun onResume() {
        super.onResume()
        bannerAdView?.resume()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) requestGps()
    }
    override fun onPause() {
        bannerAdView?.pause()
        super.onPause()
        try { locationManager.removeUpdates(this) } catch (_: Exception) {}
        sensorManager.unregisterListener(this)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) { super.onRequestPermissionsResult(requestCode, permissions, grantResults); if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) requestGps() }

    override fun onLocationChanged(location: Location) {
        val now = location.time
        if (location.hasAltitude() && lastAltitudeM != null && now > lastAltitudeTime) {
            val dt = (now - lastAltitudeTime) / 1000.0
            if (dt > 0.2) verticalSpeedFpm = ((location.altitude - lastAltitudeM!!) / dt) * 196.8504
        }
        if (location.hasAltitude()) { lastAltitudeM = location.altitude; lastAltitudeTime = now }
        latest = location
        if (tracking) savePoint(location)
        if (tutorRunning) updateTutorReadout()
        updateDashboard()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
            val matrix = FloatArray(9); SensorManager.getRotationMatrixFromVector(matrix, event.values)
            val orientation = FloatArray(3); SensorManager.getOrientation(matrix, orientation)
            compassHeading = (Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f
            if (::compassReadout.isInitialized) compassReadout.text = "%03d°".format(compassHeading.roundToInt().mod(360))
        }
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    @Deprecated("Deprecated in Android API") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun savePoint(l: Location) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(l.time))
        val item = "$stamp,${l.latitude},${l.longitude},${if (l.hasAltitude()) l.altitude else ""},${if (l.hasSpeed()) l.speed else ""},${if (l.hasBearing()) l.bearing else ""}"
        if (history.lastOrNull() != item) { history.add(item); prefs.edit().putStringSet("track", history.toSet()).apply() }
    }

    private fun showTrackHistory() {
        reset("TRACK LOG / MEMORIA LOCALE")
        content.addView(label("Data/ora, latitudine, longitudine, quota m, velocità m/s, track °", 11f, muted, false))
        history.takeLast(100).asReversed().forEach { content.addView(cardBlock("PUNTO GPS", it)) }
        content.addView(Button(this).apply { text = "CANCELLA STORICO"; setOnClickListener { history.clear(); prefs.edit().remove("track").apply(); showTrackHistory() } })
    }

    private fun showConverter() {
        reset("UNIT CONVERTER")
        val categories = listOf("Lunghezza", "Distanza nautica", "Velocità", "Massa", "Temperatura", "Pressione", "Volume", "Superficie", "Tempo", "Angoli", "Energia", "Potenza", "Forza", "Coppia", "Frequenza", "Portata volumetrica")
        val category = spinner(categories, categories[0]) { renderConversionFields(it) }
        content.addView(category)
        renderConversionFields(categories[0])
    }

    private fun renderConversionFields(category: String) {
        val spec = when (category) {
            "Lunghezza" -> listOf("m", "km", "cm", "mm", "ft", "in", "yd", "mi")
            "Distanza nautica" -> listOf("NM", "km", "m", "ft")
            "Velocità" -> listOf("kt", "km/h", "mph", "m/s", "ft/s")
            "Massa" -> listOf("kg", "g", "lb", "oz", "t")
            "Temperatura" -> listOf("°C", "°F", "K")
            "Pressione" -> listOf("hPa", "Pa", "bar", "mbar", "psi", "inHg")
            "Volume" -> listOf("L", "dL", "cL", "mL", "m³", "US gal", "Imp gal", "ft³")
            "Superficie" -> listOf("m²", "km²", "ft²", "acre", "ha")
            "Tempo" -> listOf("s", "min", "h", "day")
            "Angoli" -> listOf("°", "rad", "grad")
            "Energia" -> listOf("J", "kJ", "Wh", "kWh", "BTU")
            "Potenza" -> listOf("W", "kW", "hp", "PS")
            "Forza" -> listOf("N", "kN", "lbf", "kgf")
            "Coppia" -> listOf("Nm", "lb-ft", "lb-in")
            "Frequenza" -> listOf("Hz", "kHz", "MHz", "GHz", "rpm")
            else -> listOf("m³/s", "L/s", "L/min", "m³/h", "US gal/min")
        }
        if (content.childCount > 2) content.removeViews(2, content.childCount - 2)
        content.addView(label("Valore da convertire", 12f, muted, true))
        val input = EditText(this).apply { setText("1"); inputType = 8194; setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel) }
        content.addView(input, LinearLayout.LayoutParams(-1, dp(52)))
        val from = spinner(spec, spec[0]) {}; val to = spinner(spec, spec.getOrElse(1) { spec[0] }) {}
        content.addView(label("DA", 11f, muted, true)); content.addView(from)
        content.addView(label("A", 11f, muted, true)); content.addView(to)
        val result = label("Risultato: —", 21f, green, true).apply { setPadding(0, dp(16), 0, dp(10)) }
        content.addView(result)
        val convert = { val v = input.text.toString().toDoubleOrNull(); result.text = if (v == null) "Inserisci un numero valido" else "Risultato: ${fmt(convertValue(v, from.selectedItem.toString(), to.selectedItem.toString(), category))} ${to.selectedItem}" }
        content.addView(Button(this).apply { text = "CONVERTI"; setOnClickListener { convert() } })
        input.setOnEditorActionListener { _, _, _ -> convert(); true }
    }

    private fun convertValue(v: Double, from: String, to: String, category: String): Double {
        if (from == to) return v
        if (category == "Temperatura") {
            val c = when (from) { "°F" -> (v - 32) * 5 / 9; "K" -> v - 273.15; else -> v }
            return when (to) { "°F" -> c * 9 / 5 + 32; "K" -> c + 273.15; else -> c }
        }
        val factors = when (category) {
            "Lunghezza" -> mapOf("m" to 1.0, "km" to 1000.0, "cm" to .01, "mm" to .001, "ft" to .3048, "in" to .0254, "yd" to .9144, "mi" to 1609.344)
            "Distanza nautica" -> mapOf("NM" to 1852.0, "km" to 1000.0, "m" to 1.0, "ft" to .3048)
            "Velocità" -> mapOf("kt" to .514444, "km/h" to .277778, "mph" to .44704, "m/s" to 1.0, "ft/s" to .3048)
            "Massa" -> mapOf("kg" to 1.0, "g" to .001, "lb" to .45359237, "oz" to .0283495, "t" to 1000.0)
            "Pressione" -> mapOf("hPa" to 100.0, "Pa" to 1.0, "bar" to 100000.0, "mbar" to 100.0, "psi" to 6894.757, "inHg" to 3386.389)
            "Volume" -> mapOf("L" to .001, "dL" to .0001, "cL" to .00001, "mL" to .000001, "m³" to 1.0, "US gal" to .00378541, "Imp gal" to .00454609, "ft³" to .0283168)
            "Superficie" -> mapOf("m²" to 1.0, "km²" to 1e6, "ft²" to .092903, "acre" to 4046.856, "ha" to 10000.0)
            "Tempo" -> mapOf("s" to 1.0, "min" to 60.0, "h" to 3600.0, "day" to 86400.0)
            "Angoli" -> mapOf("°" to 1.0, "rad" to 180 / Math.PI, "grad" to .9)
            "Energia" -> mapOf("J" to 1.0, "kJ" to 1000.0, "Wh" to 3600.0, "kWh" to 3600000.0, "BTU" to 1055.056)
            "Potenza" -> mapOf("W" to 1.0, "kW" to 1000.0, "hp" to 745.7, "PS" to 735.499)
            "Forza" -> mapOf("N" to 1.0, "kN" to 1000.0, "lbf" to 4.448222, "kgf" to 9.80665)
            "Coppia" -> mapOf("Nm" to 1.0, "lb-ft" to 1.355818, "lb-in" to .112985)
            "Frequenza" -> mapOf("Hz" to 1.0, "kHz" to 1000.0, "MHz" to 1e6, "GHz" to 1e9, "rpm" to 1.0 / 60.0)
            else -> mapOf("m³/s" to 1.0, "L/s" to .001, "L/min" to .001 / 60.0, "m³/h" to 1.0 / 3600.0, "US gal/min" to .00378541 / 60.0)
        }
        return v * (factors[from] ?: 1.0) / (factors[to] ?: 1.0)
    }

    private fun showClimb() {
        reset("CLIMB GRADIENT CALCULATOR")
        content.addView(label("Inserisci uno dei tre parametri (VS, gradiente o angolo) e la GS: il calcolatore ricava automaticamente gli altri.", 12f, muted, false))

        val speeds = (115..200 step 5).map { it.toString() }
        val rates = (0..3000 step 50).map { it.toString() }
        content.addView(label("GROUND SPEED (KT)", 12f, muted, true).apply { setPadding(0, dp(12), 0, 0) })
        val gs = spinner(speeds, "140") {}
        content.addView(gs)

        content.addView(label("PARAMETRO DA INSERIRE", 12f, muted, true).apply { setPadding(0, dp(12), 0, 0) })
        val modes = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setBackgroundColor(panel)
        }
        val modeVs = RadioButton(this).apply { id = View.generateViewId(); text = "Vertical speed (ft/min)"; setTextColor(white); isChecked = true }
        val modePct = RadioButton(this).apply { id = View.generateViewId(); text = "Climb gradient (%)"; setTextColor(white) }
        val modeAngle = RadioButton(this).apply { id = View.generateViewId(); text = "Climb angle (°)"; setTextColor(white) }
        modes.addView(modeVs); modes.addView(modePct); modes.addView(modeAngle)
        content.addView(modes)

        val vsSpinner = spinner(rates, "500") {}
        val numericInput = EditText(this).apply {
            setText("3.50")
            hint = "Inserisci valore"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val inputContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(inputContainer)
        fun renderInput() {
            inputContainer.removeAllViews()
            when (modes.checkedRadioButtonId) {
                modeVs.id -> {
                    inputContainer.addView(label("VERTICAL SPEED (FT/MIN)", 12f, muted, true))
                    inputContainer.addView(vsSpinner)
                }
                modePct.id -> {
                    inputContainer.addView(label("CLIMB GRADIENT (%)", 12f, muted, true))
                    numericInput.setText("3.50")
                    inputContainer.addView(numericInput, LinearLayout.LayoutParams(-1, dp(50)))
                }
                else -> {
                    inputContainer.addView(label("CLIMB ANGLE (°)", 12f, muted, true))
                    numericInput.setText("2.00")
                    inputContainer.addView(numericInput, LinearLayout.LayoutParams(-1, dp(50)))
                }
            }
        }
        modes.setOnCheckedChangeListener { _, _ -> renderInput() }
        renderInput()

        val vsResult = label("VERTICAL SPEED: —", 20f, white, true).apply { setPadding(0, dp(16), 0, dp(4)) }
        val pctResult = label("GRADIENT: —", 23f, green, true)
        val degResult = label("ANGLE: —", 21f, white, true)
        val detail = label("", 12f, muted, false)
        content.addView(vsResult); content.addView(pctResult); content.addView(degResult); content.addView(detail)

        val calculate = {
            val g = gs.selectedItem.toString().toDoubleOrNull() ?: 0.0
            val horizontalFpm = g * 6076.12 / 60.0
            val mode = modes.checkedRadioButtonId
            val verticalFpm: Double
            val ratio: Double
            when (mode) {
                modeVs.id -> {
                    verticalFpm = vsSpinner.selectedItem.toString().toDoubleOrNull() ?: 0.0
                    ratio = if (horizontalFpm > 0.0) verticalFpm / horizontalFpm else 0.0
                }
                modePct.id -> {
                    val percent = numericInput.text.toString().replace(',', '.').toDoubleOrNull()
                    ratio = (percent ?: 0.0).coerceAtLeast(0.0) / 100.0
                    verticalFpm = ratio * horizontalFpm
                }
                else -> {
                    val angle = numericInput.text.toString().replace(',', '.').toDoubleOrNull()
                    ratio = kotlin.math.tan(Math.toRadians((angle ?: 0.0).coerceIn(0.0, 89.99)))
                    verticalFpm = ratio * horizontalFpm
                }
            }
            val gradient = ratio * 100.0
            val angle = Math.toDegrees(atan(ratio))
            vsResult.text = "VERTICAL SPEED: ${"%.0f".format(Locale.US, verticalFpm)} ft/min"
            pctResult.text = "GRADIENT: ${"%.2f".format(Locale.US, gradient)} %"
            degResult.text = "ANGLE: ${"%.2f".format(Locale.US, angle)}°"
            detail.text = "GS ${g.toInt()} kt  ·  componente orizzontale ${fmt(horizontalFpm)} ft/min"
        }
        // Label return from the calculation lambda is avoided by validating before calculation.
        val calculateButton = Button(this).apply {
            text = "CALCOLA"
            setOnClickListener {
                val mode = modes.checkedRadioButtonId
                val entered = numericInput.text.toString().replace(',', '.').toDoubleOrNull()
                if (mode == modePct.id && (entered == null || entered < 0.0)) {
                    Toast.makeText(this@MainActivity, "Inserisci un gradiente percentuale valido", Toast.LENGTH_SHORT).show()
                } else if (mode == modeAngle.id && (entered == null || entered < 0.0 || entered >= 90.0)) {
                    Toast.makeText(this@MainActivity, "Inserisci un angolo tra 0° e 89,99°", Toast.LENGTH_SHORT).show()
                } else {
                    calculate.invoke()
                }
            }
        }
        content.addView(calculateButton)
        calculate.invoke()

        content.addView(label("TABELLA COMPLETA · % / °", 16f, white, true).apply { setPadding(0, dp(20), 0, dp(8)) })
        content.addView(label("Righe = ft/min · colonne = GS in kt. Ogni cella mostra gradiente % / angolo °.", 11f, muted, false))
        val horizontal = HorizontalScrollView(this)
        val table = TableLayout(this).apply { isStretchAllColumns = false }
        val header = TableRow(this)
        header.addView(tableCell("ft/min", true, 78))
        for (g in 115..200 step 5) header.addView(tableCell(g.toString(), true, 94))
        table.addView(header)
        for (f in 0..3000 step 50) {
            val tr = TableRow(this)
            tr.addView(tableCell(f.toString(), true, 78))
            for (g in 115..200 step 5) {
                val horizontalFpm = g * 6076.12 / 60.0
                val ratio = f / horizontalFpm
                val gradient = ratio * 100.0
                val angle = Math.toDegrees(atan(ratio))
                tr.addView(tableCell(String.format(Locale.US, "%.2f / %.2f", gradient, angle), false, 94))
            }
            table.addView(tr)
        }
        horizontal.addView(table)
        content.addView(horizontal, LinearLayout.LayoutParams(-1, dp(520)))
    }

    private fun showCrosswind() {
        reset("CROSSWIND CALCULATOR")
        content.addView(label("Componenti del vento sostenuto e delle raffiche rispetto all'asse pista. Direzione inserita come provenienza (FROM).", 12f, muted, false))
        content.addView(label("RUNWAY", 12f, muted, true).apply { setPadding(0, dp(14), 0, dp(4)) })
        val runway = spinner((1..36).map { "%02d".format(it) }, "09") {}
        content.addView(runway)
        fun field(title: String, hintText: String): EditText {
            content.addView(label(title, 12f, muted, true).apply { setPadding(0, dp(10), 0, dp(4)) })
            return EditText(this).apply {
                hint = hintText; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                setSingleLine(true); setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel)
                setPadding(dp(12), dp(8), dp(12), dp(8)); content.addView(this, LinearLayout.LayoutParams(-1, dp(48)))
            }
        }
        val dir = field("WIND FROM (°)", "0–360°")
        val speed = field("WIND SPEED (KT)", "Sustained wind")
        val gust = field("GUST SPEED (KT) · OPTIONAL", "Gust speed; leave blank if none")
        val heading = label("RUNWAY HEADING: —", 13f, blue, true).apply { setPadding(0, dp(12), 0, dp(8)) }
        content.addView(heading)
        fun result(title: String): LinearLayout { val v=metric(title,"—","KT"); content.addView(v,LinearLayout.LayoutParams(-1,dp(78)).apply{bottomMargin=dp(6)}); return v }
        val head = result("HEADWIND · SUSTAINED")
        val tail = result("TAILWIND · SUSTAINED")
        val cross = result("CROSSWIND · SUSTAINED")
        val gustHead = result("HEADWIND · GUST")
        val gustTail = result("TAILWIND · GUST")
        val gustCross = result("CROSSWIND · GUST")
        val detail = label("Inserisci i dati e premi CALCOLA.", 12f, muted, false).apply { setPadding(0, dp(8), 0, dp(8)) }
        content.addView(detail)
        fun update(box: LinearLayout, value: Double, subtitle: String = "") {
            (box.getChildAt(1) as TextView).text = fmt(value)
            if (box.childCount > 2) (box.getChildAt(2) as TextView).text = subtitle
        }
        content.addView(Button(this).apply { text = "CALCOLA"; setOnClickListener {
            val rwy=runway.selectedItem.toString().toInt(); val hdg=rwy*10.0
            val d=dir.text.toString().replace(',','.').toDoubleOrNull()
            val ws=speed.text.toString().replace(',','.').toDoubleOrNull()
            val gs=if(gust.text.isNullOrBlank()) ws else gust.text.toString().replace(',','.').toDoubleOrNull()
            if(d==null || d !in 0.0..360.0 || ws==null || ws<0 || gs==null || gs<ws) { Toast.makeText(this@MainActivity,"Controlla direzione, vento e raffica (raffica ≥ vento sostenuto).",Toast.LENGTH_LONG).show(); return@setOnClickListener }
            fun components(v:Double):Triple<Double,Double,Double>{ val a=Math.toRadians(((d-hdg+540.0)%360.0)-180.0); val x=v*cos(a); val y=v*sin(a); return Triple(x.coerceAtLeast(0.0),(-x).coerceAtLeast(0.0),kotlin.math.abs(y)) }
            val a=components(ws); val g=components(gs)
            heading.text="RUNWAY ${"%02d".format(rwy)} · HEADING ${"%03d".format(hdg.toInt())}°"
            update(head,a.first); update(tail,a.second); update(cross,a.third,if(a.third<0.05) "ALIGNED" else if(sin(Math.toRadians(((d-hdg+540.0)%360.0)-180.0))>0) "FROM RIGHT" else "FROM LEFT")
            update(gustHead,g.first); update(gustTail,g.second); update(gustCross,g.third,if(g.third<0.05) "ALIGNED" else if(sin(Math.toRadians(((d-hdg+540.0)%360.0)-180.0))>0) "FROM RIGHT" else "FROM LEFT")
            detail.text="Vento ${fmt(ws)} kt · raffica ${fmt(gs)} kt · incremento ${fmt(gs-ws)} kt. Componenti calcolate separatamente."
        } })
        content.addView(label("Il numero pista definisce l'asse nominale in decine di gradi. Verificare sempre la direzione MAG/TRUE, i limiti AFM/POH e le condizioni effettive.",11f,muted,false).apply{setPadding(0,dp(12),0,dp(8))})
    }

    private fun showFlightPlanning() {
        reset("FLIGHT PLANNING · P.180 AVANTI II")
        content.addView(label("Aircraft: P.180 Avanti II · PT6A-66B · profilo collegato alla scheda AIRCRAFT",12f,green,true))
        content.addView(label("Crea e archivia localmente i tuoi piani. Il generatore produce un testo ICAO FPL da verificare prima della presentazione. L'invio diretto a EUROCONTROL non è attivo: richiede accesso NM B2B e autorizzazioni dell'operatore.",11f,muted,false).apply{setPadding(0,dp(8),0,dp(12))})
        fun f(key:String,hintText:String):EditText { content.addView(label(hintText,11f,muted,true).apply{setPadding(0,dp(6),0,dp(3))}); return EditText(this).apply { hint=hintText; setText(prefs.getString("fpl_$key","")); setSingleLine(true); setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel); setPadding(dp(12),dp(8),dp(12),dp(8)); content.addView(this,LinearLayout.LayoutParams(-1,dp(46))) } }
        val callsign=f("callsign","Item 7 · Aircraft identification / callsign")
        val rules=f("rules","Item 8 · Flight rules (I / V / Y / Z)")
        val aircraftTypeField=f("type","Item 9 · Number / type / wake category (es. 1P180/M)")
        val equipment=f("equipment","Item 10 · Equipment / surveillance")
        val departure=f("departure","Item 13 · Departure aerodrome (ICAO)")
        val time=f("time","Item 13 · EOBT UTC (HHMM)")
        val route=f("route","Item 15 · Route")
        val destination=f("destination","Item 16 · Destination aerodrome (ICAO)")
        val eet=f("eet","Item 16 · Total EET (HHMM)")
        val alternate=f("alternate","Item 16 · Alternate aerodrome(s)")
        val other=f("other","Item 18 · Other information (PBN/, REG/, OPR/, DOF/...) ")
        val endurance=f("endurance","Item 19 · Endurance (HHMM)")
        val persons=f("persons","Item 19 · Persons on board")
        val pilot=f("pilot","Item 19 · Pilot in command / contact")
        val output=label("Il testo FPL generato apparirà qui.",11f,white,false).apply{setPadding(dp(10),dp(10),dp(10),dp(10));setBackgroundColor(panel)}
        fun build():String {
            val a=callsign.text.toString().trim().uppercase(); val b=rules.text.toString().trim().uppercase()
            val c=aircraftTypeField.text.toString().trim().uppercase(); val d=equipment.text.toString().trim().uppercase()
            val e=departure.text.toString().trim().uppercase(); val t=time.text.toString().trim()
            val r=route.text.toString().trim().uppercase(); val dest=destination.text.toString().trim().uppercase()
            val et=eet.text.toString().trim(); val alt=alternate.text.toString().trim().uppercase()
            val o=other.text.toString().trim().uppercase(); val end=endurance.text.toString().trim()
            val p=persons.text.toString().trim(); val pc=pilot.text.toString().trim()
            return "(FPL-$a-$b\n-$c-$d\n-$e$t\n-$r\n-$dest$et $alt\n-$o\n-E/$end P/$p C/$pc)"
        }
        content.addView(Button(this).apply{text="GENERATE ICAO FPL";setOnClickListener{ if(listOf(callsign,rules,aircraftTypeField,equipment,departure,time,route,destination,eet).any{it.text.isNullOrBlank()}) { Toast.makeText(this@MainActivity,"Completa almeno i campi obbligatori del piano.",Toast.LENGTH_LONG).show() } else output.text=build() }},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(12)})
        content.addView(output,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8)})
        content.addView(Button(this).apply{text="SAVE FLIGHT PLAN";setOnClickListener{ val raw=build(); val id=System.currentTimeMillis().toString(); val saved=prefs.getStringSet("saved_fpls",emptySet())?.toMutableSet()?:mutableSetOf(); saved.add("$id|${callsign.text}|${departure.text}-${destination.text}|$raw"); prefs.edit().putStringSet("saved_fpls",saved).apply(); listOf("callsign" to callsign,"rules" to rules,"type" to aircraftTypeField,"equipment" to equipment,"departure" to departure,"time" to time,"route" to route,"destination" to destination,"eet" to eet,"alternate" to alternate,"other" to other,"endurance" to endurance,"persons" to persons,"pilot" to pilot).forEach{(k,v)->prefs.edit().putString("fpl_$k",v.text.toString()).apply()}; Toast.makeText(this@MainActivity,"Piano salvato su questo dispositivo",Toast.LENGTH_SHORT).show() }},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        content.addView(Button(this).apply{text="SHOW SAVED FLIGHT PLANS";setOnClickListener{ val saved=prefs.getStringSet("saved_fpls",emptySet())?.toList()?.sortedDescending().orEmpty(); output.text=if(saved.isEmpty()) "Nessun piano salvato." else saved.joinToString("\n\n----------------\n\n"){it.substringAfter('|').substringAfter('|')} }},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        content.addView(Button(this).apply{text="SHARE / EXPORT FPL";setOnClickListener{val txt=if(output.text.startsWith("Il testo")) build() else output.text.toString(); val send=Intent(Intent.ACTION_SEND); send.setType("text/plain"); send.putExtra(Intent.EXTRA_SUBJECT,"ICAO Flight Plan"); send.putExtra(Intent.EXTRA_TEXT,txt); startActivity(Intent.createChooser(send,"Export flight plan"))}},LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(8)})
        content.addView(label("Attenzione: il generatore è un supporto alla compilazione, non valida route, FIR, slot, NOTAM, AIP, fuel, alternate o regole IFPS. Il filing tramite NM B2B è riservato ai soggetti eleggibili e autorizzati.",11f,Color.rgb(255,190,90),true).apply{setPadding(0,dp(14),0,dp(16))})
    }

    private fun showClock() {
        reset("CLOCK / SVEGLIA · TIMER · CRONOMETRO")
        content.addView(label("SVEGLIA", 14f, blue, true).apply { setPadding(0, dp(8), 0, dp(6)) })
        content.addView(Button(this).apply { text = "IMPOSTA SVEGLIA"; setOnClickListener {
            val now = Calendar.getInstance()
            TimePickerDialog(this@MainActivity, { _, hour, minute ->
                val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }
                scheduleClockAlert(cal.timeInMillis, "AeroPhone Cockpit · Sveglia")
                Toast.makeText(this@MainActivity, "Sveglia impostata per %02d:%02d".format(hour, minute), Toast.LENGTH_LONG).show()
            }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
        } })
        content.addView(label("TIMER", 14f, blue, true).apply { setPadding(0, dp(16), 0, dp(6)) })
        val timerMinutes = numericField("Minuti", "5", false); val timerSeconds = numericField("Secondi", "0", false)
        content.addView(timerMinutes); content.addView(timerSeconds)
        content.addView(Button(this).apply { text = "AVVIA TIMER"; setOnClickListener {
            val m = timerMinutes.text.toString().toLongOrNull() ?: 0L; val sec = timerSeconds.text.toString().toLongOrNull() ?: 0L
            if (m < 0 || sec !in 0..59 || m + sec == 0L) Toast.makeText(this@MainActivity, "Inserisci una durata valida", Toast.LENGTH_SHORT).show()
            else { scheduleClockAlert(System.currentTimeMillis() + (m * 60 + sec) * 1000, "AeroPhone Cockpit · Timer scaduto"); Toast.makeText(this@MainActivity, "Timer avviato", Toast.LENGTH_SHORT).show() }
        } })
        content.addView(label("CRONOMETRO", 14f, blue, true).apply { setPadding(0, dp(16), 0, dp(6)) })
        clockReadout = label("00:00:00.0", 32f, white, true); content.addView(clockReadout)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply { text = "START / PAUSA"; setOnClickListener {
            if (stopwatchRunning) { stopwatchElapsed += SystemClock.elapsedRealtime() - stopwatchStart; stopwatchRunning = false }
            else { stopwatchStart = SystemClock.elapsedRealtime(); stopwatchRunning = true; updateStopwatch() }
            updateStopwatch()
        } }, LinearLayout.LayoutParams(0, dp(48), 1f))
        row.addView(Button(this).apply { text = "RESET"; setOnClickListener { stopwatchRunning = false; stopwatchElapsed = 0L; updateStopwatch() } }, LinearLayout.LayoutParams(0, dp(48), 1f))
        content.addView(row)
        content.addView(label("Gli avvisi sono notifiche sonore Android. Consenti le notifiche e l'accesso alle sveglie esatte nelle impostazioni se richiesto dal dispositivo.", 11f, muted, false).apply { setPadding(0, dp(12), 0, 0) })
    }

    private fun scheduleClockAlert(atMillis: Long, title: String) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 52)
            Toast.makeText(this, "Consenti le notifiche e poi imposta nuovamente l'avviso", Toast.LENGTH_LONG).show()
            return
        }
        val am = getSystemService(ALARM_SERVICE) as AlarmManager
        val id = (atMillis % Int.MAX_VALUE).toInt()
        val intent = Intent(this, ClockAlertReceiver::class.java).putExtra("title", title)
        val pi = PendingIntent.getBroadcast(this, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
                startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)); Toast.makeText(this, "Autorizza le sveglie esatte e ripeti l'operazione", Toast.LENGTH_LONG).show(); return
            }
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        } catch (_: SecurityException) { Toast.makeText(this, "Permesso sveglie esatte non disponibile", Toast.LENGTH_LONG).show() }
    }

    private fun updateStopwatch() {
        val elapsed = stopwatchElapsed + if (stopwatchRunning) SystemClock.elapsedRealtime() - stopwatchStart else 0L
        val tenths = elapsed / 100L; val mins = tenths / 600; val secs = (tenths / 10) % 60; val dec = tenths % 10
        clockReadout?.text = "%02d:%02d:%02d.%d".format(tenths / 36000, mins % 60, secs, dec)
        if (stopwatchRunning) uiHandler.postDelayed({ updateStopwatch() }, 100)
    }

    private fun showScientificCalculator() {
        reset("SCIENTIFIC CALCULATOR")
        val display = EditText(this).apply { setText(calcExpression); textSize = 25f; setTextColor(white); setHintTextColor(muted); hint = "0"; setSingleLine(true); inputType = android.text.InputType.TYPE_CLASS_TEXT; setBackgroundColor(panel); setPadding(dp(12), dp(14), dp(12), dp(14)) }
        content.addView(display, LinearLayout.LayoutParams(-1, dp(64)))
        val rows = listOf(listOf("sin(", "cos(", "tan(", "√(", "("), listOf("log(", "ln(", "x²", "^", ")"), listOf("7", "8", "9", "÷", "AC"), listOf("4", "5", "6", "×", "⌫"), listOf("1", "2", "3", "−", "π"), listOf("0", ".", "Ans", "+", "="))
        var answer = 0.0
        rows.forEach { values ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            values.forEach { key -> line.addView(Button(this).apply { text = key; textSize = 14f; setOnClickListener {
                when (key) {
                    "AC" -> display.setText("")
                    "⌫" -> { val t = display.text.toString(); display.setText(t.dropLast(1)); display.setSelection(display.text.length) }
                    "=" -> try { answer = ExpressionParser(display.text.toString()).parse(); display.setText(if (answer.isFinite()) String.format(Locale.US, "%.10g", answer) else "Errore") } catch (_: Exception) { display.setText("Errore") }
                    "Ans" -> display.append(answer.toString())
                    "π" -> display.append(Math.PI.toString())
                    "x²" -> display.append("^2")
                    "÷" -> display.append("/"); "×" -> display.append("*"); "−" -> display.append("-")
                    else -> display.append(key)
                }
            } }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }) }
            content.addView(line)
        }
        content.addView(label("Funzioni trigonometriche in gradi · sin, cos, tan, log (base 10), ln, √, potenze e parentesi.", 11f, muted, false).apply { setPadding(0, dp(10), 0, 0) })
    }

    private fun showTutor() {
        tutorRunning = prefs.getBoolean(TutorTrackingService.KEY_RUNNING, false)
        reset("TUTOR · VELOCITÀ MEDIA GPS")
        content.addView(label("Avvia al passaggio sotto la prima telecamera e premi STOP al passaggio sotto la seconda. La registrazione continua anche con lo schermo spento o AeroPhone Cockpit in background, tramite un servizio GPS Android con notifica persistente.", 12f, muted, false))
        val tutorSpeedUnit = prefs.getString("tutor_speed_unit", "km/h") ?: "km/h"
        content.addView(label("UNITÀ VELOCITÀ", 11f, muted, true).apply { setPadding(0, dp(10), 0, dp(2)) })
        val speedUnits = listOf("km/h", "mph", "kt")
        val speedSelector = spinner(speedUnits, tutorSpeedUnit) { unit ->
            prefs.edit().putString("tutor_speed_unit", unit).apply()
            updateTutorReadout()
        }
        content.addView(speedSelector, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(7) })
        val distance = metric("DISTANZA GPS", "0", "KM")
        val elapsed = metric("TEMPO", "00:00", "MIN:SEC")
        val average = metric("VELOCITÀ MEDIA", "—", tutorSpeedUnit.uppercase(Locale.ROOT))
        val pace = metric("PASSO MEDIO", "—", "MIN/KM")
        content.addView(distance); content.addView(elapsed); content.addView(average); content.addView(pace)
        tutorReadout = label("Registrazione non attiva", 12f, muted, true).apply { setPadding(0, dp(10), 0, dp(8)) }; content.addView(tutorReadout)
        val startStop = Button(this).apply { text = if (tutorRunning) "STOP REGISTRAZIONE" else "AVVIA REGISTRAZIONE"; setOnClickListener {
            if (!tutorRunning) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) { requestGps(); return@setOnClickListener }
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 52)
                    Toast.makeText(this@MainActivity, "Consenti le notifiche e premi nuovamente AVVIA REGISTRAZIONE.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val now = SystemClock.elapsedRealtime()
                prefs.edit().putFloat(TutorTrackingService.KEY_DISTANCE_M, 0f)
                    .putLong(TutorTrackingService.KEY_START_ELAPSED, now)
                    .putLong(TutorTrackingService.KEY_END_ELAPSED, 0L)
                    .putBoolean(TutorTrackingService.KEY_RUNNING, true).apply()
                tutorRunning = true
                tracking = false
                val serviceIntent = Intent(this@MainActivity, TutorTrackingService::class.java).putExtra(TutorTrackingService.EXTRA_COMMAND, TutorTrackingService.COMMAND_START)
                try {
                    if (Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
                } catch (e: Exception) {
                    tutorRunning = false
                    prefs.edit().putBoolean(TutorTrackingService.KEY_RUNNING, false).apply()
                    Toast.makeText(this@MainActivity, "Impossibile avviare il tracking GPS: verifica i permessi di posizione.", Toast.LENGTH_LONG).show()
                }
            } else {
                tutorRunning = false
                startService(Intent(this@MainActivity, TutorTrackingService::class.java).putExtra(TutorTrackingService.EXTRA_COMMAND, TutorTrackingService.COMMAND_STOP))
            }
            showTutor()
        } }
        content.addView(startStop)
        content.addView(label("La media è distanza GPS / tempo trascorso. Android mostrerà una notifica persistente mentre il tracking è attivo. Concedi la posizione precisa e consenti le notifiche. La precisione dipende dal GPS e non sostituisce il sistema ufficiale Tutor.", 11f, muted, false).apply { setPadding(0, dp(12), 0, 0) })
        updateTutorReadout()
    }

    private fun updateTutorReadout() {
        tutorRunning = prefs.getBoolean(TutorTrackingService.KEY_RUNNING, false)
        val start = prefs.getLong(TutorTrackingService.KEY_START_ELAPSED, 0L)
        val end = prefs.getLong(TutorTrackingService.KEY_END_ELAPSED, 0L)
        val now = if (tutorRunning) SystemClock.elapsedRealtime() else if (end > 0L) end else start
        val elapsed = if (start > 0L) (now - start).coerceAtLeast(0L) else 0L
        val distanceM = prefs.getFloat(TutorTrackingService.KEY_DISTANCE_M, 0f).toDouble()
        val km = distanceM / 1000.0; val hours = elapsed / 3600000.0
        val avgKmh = if (hours > 0) km / hours else 0.0
        val selectedUnit = prefs.getString("tutor_speed_unit", "km/h") ?: "km/h"
        val avgDisplay = when (selectedUnit) {
            "mph" -> avgKmh * 0.621371
            "kt" -> avgKmh * 0.539957
            else -> avgKmh
        }
        val paceMinPerKm = if (avgKmh > 0.0) 60.0 / avgKmh else 0.0
        readouts["DISTANZA GPS"]?.text = String.format(Locale.US, "%.2f", km)
        readouts["TEMPO"]?.text = "%02d:%02d".format(elapsed / 60000, (elapsed / 1000) % 60)
        readouts["VELOCITÀ MEDIA"]?.text = if (elapsed > 0 && km > 0) String.format(Locale.US, "%.1f", avgDisplay) else "—"
        unitReadouts["VELOCITÀ MEDIA"]?.text = selectedUnit.uppercase(Locale.ROOT)
        readouts["PASSO MEDIO"]?.text = if (avgKmh > 0.0) {
            val totalSeconds = (paceMinPerKm * 60.0).roundToInt()
            "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
        } else "—"
        tutorReadout?.text = if (tutorRunning) "● REGISTRAZIONE ATTIVA · GPS IN BACKGROUND" else "Registrazione ferma"
        if (tutorRunning) uiHandler.postDelayed({ updateTutorReadout() }, 1000)
    }

    private fun numericField(hintText: String, initial: String, decimal: Boolean): EditText = EditText(this).apply {
        hint = hintText; setText(initial); inputType = (android.text.InputType.TYPE_CLASS_NUMBER or (if (decimal) android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL else 0))
        setTextColor(white); setHintTextColor(muted); setBackgroundColor(panel); setPadding(dp(12), dp(8), dp(12), dp(8)); layoutParams = LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(5) }
    }

    private class ExpressionParser(private val source: String) {
        private var pos = 0
        fun parse(): Double { val v = expression(); skip(); require(pos == source.length); return v }
        private fun skip() { while (pos < source.length && source[pos].isWhitespace()) pos++ }
        private fun eat(c: Char): Boolean { skip(); if (pos < source.length && source[pos] == c) { pos++; return true }; return false }
        private fun expression(): Double { var x = term(); while (true) { x = when { eat('+') -> x + term(); eat('-') -> x - term(); else -> return x } } }
        private fun term(): Double { var x = power(); while (true) { x = when { eat('*') -> x * power(); eat('/') -> x / power(); else -> return x } } }
        private fun power(): Double { var x = unary(); if (eat('^')) x = Math.pow(x, power()); return x }
        private fun unary(): Double { if (eat('-')) return -unary(); if (eat('+')) return unary(); return atom() }
        private fun atom(): Double {
            skip(); if (eat('(')) { val x = expression(); require(eat(')')); return x }
            if (pos < source.length && source[pos].isLetter()) { val start = pos; while (pos < source.length && source[pos].isLetter()) pos++; val fn = source.substring(start, pos).lowercase(); require(eat('(')); val a = expression(); require(eat(')')); return when(fn) { "sin" -> sin(Math.toRadians(a)); "cos" -> cos(Math.toRadians(a)); "tan" -> kotlin.math.tan(Math.toRadians(a)); "sqrt" -> kotlin.math.sqrt(a); "log" -> kotlin.math.log10(a); "ln" -> kotlin.math.ln(a); "abs" -> kotlin.math.abs(a); else -> error("funzione") } }
            val start = pos; while (pos < source.length && (source[pos].isDigit() || source[pos] == '.' || source[pos] == ',')) pos++; require(pos > start); return source.substring(start,pos).replace(',','.').toDouble()
        }
    }

    private fun tableCell(textValue: String, header: Boolean, widthDp: Int): TextView = TextView(this).apply {
        text = textValue; textSize = if (header) 10f else 9f; setTextColor(if (header) blue else white)
        gravity = Gravity.CENTER; setPadding(dp(3), dp(7), dp(3), dp(7)); minWidth = dp(widthDp)
        setBackgroundColor(if (header) Color.rgb(25, 52, 73) else panel)
    }
    private fun unitSelector(items: List<String>, selected: String, changed: (String) -> Unit): Button {
        return Button(this).apply {
            text = "$selected  ▾"
            isAllCaps = false
            isClickable = true
            isFocusable = true
            minHeight = dp(44)
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener {
                val current = items.indexOf(selected).coerceAtLeast(0)
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Seleziona unità di misura")
                    .setSingleChoiceItems(items.toTypedArray(), current) { dialog, which ->
                        val choice = items[which]
                        text = "$choice  ▾"
                        changed(choice)
                        dialog.dismiss()
                    }
                    .setNegativeButton("ANNULLA", null)
                    .show()
            }
        }
    }

    private fun spinner(items: List<String>, selected: String, changed: (String) -> Unit): Spinner {
        return Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
            val initial = items.indexOf(selected).coerceAtLeast(0)
            setSelection(initial, false)
            var currentSelection = selected
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val value = items[position]
                    if (value != currentSelection) {
                        currentSelection = value
                        changed(value)
                    }
                }
            }
        }
    }
    private fun metric(title: String, value: String, unit: String): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(13), dp(10), dp(13), dp(10)); setBackgroundColor(panel)
        addView(label(title, 10f, muted, true))
        val valueView = label(value, 27f, white, true); readouts[title] = valueView; addView(valueView)
        val unitView = label(unit, 10f, blue, true); unitReadouts[title] = unitView; addView(unitView)
    }
    private fun cardBlock(title: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(12)); setBackgroundColor(panel)
        addView(label(title, 10f, blue, true)); addView(label(value, 14f, white, false).apply { setPadding(0, dp(5), 0, 0) })
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }
    }
    private fun label(textValue: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = textValue; textSize = size; setTextColor(color); if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }
    private fun fmt(v: Double) = if (v.isFinite()) String.format(Locale.US, "%.1f", v) else "—"
    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
}
