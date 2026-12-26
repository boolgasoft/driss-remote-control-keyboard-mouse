package boolgasoft.driss.ui.activity

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import boolgasoft.funcboard.KeyboardDef
import boolgasoft.funcboard.KeyboardLoader
import boolgasoft.funcboard.LayoutCatalog
import boolgasoft.funcboard.LayoutNotFoundException
import boolgasoft.funcboard.OnKeyboardListener
import boolgasoft.funcboard.compose.Funcboard
import boolgasoft.funcboard.compose.FuncboardState
import boolgasoft.driss.App
import boolgasoft.driss.ConnectionEvents
import boolgasoft.driss.R
import boolgasoft.driss.core.keyboard.KeyCommands
import boolgasoft.driss.pref.ConnectPref
import boolgasoft.driss.core.keyboard.ServerKeyboard
import boolgasoft.driss.core.layout.LayoutAdvice
import boolgasoft.driss.protocol.AuthenticationCommandResponse
import boolgasoft.driss.protocol.BaseCommand
import boolgasoft.driss.protocol.CharsetCommand
import boolgasoft.driss.protocol.ICommandReceiver
import boolgasoft.driss.protocol.MouseButtonCommand
import boolgasoft.driss.protocol.MouseMoveCommand
import boolgasoft.driss.protocol.MouseWheelCommand
import boolgasoft.driss.protocol.ServerUIVisibilityCommand
import boolgasoft.driss.release.AppUpdateAdvice
import boolgasoft.driss.ui.funcboardSkin
import boolgasoft.driss.ui.event.OnTouchpadEventListener
import boolgasoft.driss.ui.event.TouchpadEvent
import boolgasoft.driss.ui.keyboard.AndroidLayouts
import boolgasoft.driss.ui.keyboard.tryLoading
import boolgasoft.driss.ui.settings.DrissSettings
import boolgasoft.driss.ui.settings.MyLayoutsWindow
import boolgasoft.driss.ui.view.LockableButton
import boolgasoft.driss.ui.view.TouchpadArea
import boolgasoft.driss.update.AppInstaller
import boolgasoft.driss.update.AppUpdateCheck
import boolgasoft.driss.update.actOnUpdate
import boolgasoft.driss.update.installable
import boolgasoft.driss.update.updateText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ControlActivity : DrissActivity(), ICommandReceiver, OnTouchpadEventListener, ConnectionEvents {

    /** The pairing code or changed-key dialog shown, closed when the screen goes. */
    private var mSecurityDialog: AlertDialog? = null


    override val isControlScreen: Boolean get() = true

    private lateinit var mTouchpadArea: TouchpadArea

    private lateinit var mLeftLockableButton: LockableButton
    private lateinit var mMiddleLockableButton: LockableButton
    private lateinit var mRightLockableButton: LockableButton
    /** Sends the signs of life while one of them is locked. */
    private val mHeldSignHandler = Handler(Looper.getMainLooper())

    private val mKeyboard = FuncboardState()
    /** The setting's, read again on resume: the keyboard follows it at once. */
    private val mKeyVibrationMs = mutableIntStateOf(DrissSettings.KEYBOARD_VIBRATION.default.toInt())

    /** The special keys panel replaces the layout when it is active. */
    private var mLayoutDef: KeyboardDef? = null
    private var mPanelDef: KeyboardDef? = null
    private var mSymbolsDef: KeyboardDef? = null
    /** File name of the layout shown: "layout-azerty-fr". */
    private var mLayoutId: String? = null
    /** The loads of the keyboard run one at a time, in the order asked (the mutex is fair). */
    private val mLoadLock = Mutex()
    /** The first load is over, the window may be drawn. */
    private var mFirstLoadDone = false

    /** Banner shown when the PC can hardly type the chosen layout. */
    private lateinit var mLayoutBanner: View
    private lateinit var mLayoutBannerSwitch: View
    private lateinit var mLayoutBannerText: TextView
    /** The character list the banner was computed for, and whether it was closed. */
    private var mBannerCharset: Set<Int>? = null
    private var mBannerClosed = false
    /** Discards a computation overtaken by a newer one. */
    private var mBannerRequest = 0

    /** Banner shown while the local network is not allowed (Android 17 and later). */
    private lateinit var mNetworkBanner: View
    /** Banner of a newer version of DRISS, and what it shows. */
    private lateinit var mUpdateBanner: View
    private lateinit var mUpdateBannerText: TextView
    private lateinit var mUpdateBannerAction: Button
    private var mUpdateAdvice: AppUpdateAdvice = AppUpdateAdvice.None
    /** AppUpdateCheck's word, on any thread: the banner is redone on the UI thread. */
    private val mUpdateListener: () -> Unit = { runOnUiThread { updateUpdateBanner() } }
    /** Asked once by itself; after a refusal, only from the banner. */
    private var mLocalNetworkAsked = false
    /** Refused and Android no longer shows the question: the banner opens the settings. */
    private var mLocalNetworkToSettings = false
    private val mLocalNetworkRequest =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { lGranted ->
            // granted: onResume, which follows, connects
            if (!lGranted) {
                mLocalNetworkToSettings = !shouldShowRequestPermissionRationale(PERMISSION_LOCAL_NETWORK)
            }
        }
    /** What the keyboard shows: the letters, the special panel, the symbols. */
    private var mShownDef: KeyboardDef? = null
    /** Last known platform of the server: on a Mac, Command takes the place of Ctrl. */
    private var mPlatformMac = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.activity_control)
        keepContentClearOfSystemBars()

        supportActionBar?.elevation = 0f // remove actionbar borders
        supportActionBar?.setDisplayHomeAsUpEnabled(true) // show back button

        mTouchpadArea = findViewById(R.id.touchpadArea)
        mTouchpadArea.setOnTouchpadEventListener(this)

        mLeftLockableButton = findViewById(R.id.leftMouseButton)
        mLeftLockableButton.setOnTouchpadEventListener(this)

        mMiddleLockableButton = findViewById(R.id.middleMouseButton)
        mMiddleLockableButton.setOnTouchpadEventListener(this)

        mRightLockableButton = findViewById(R.id.rightMouseButton)
        mRightLockableButton.setOnTouchpadEventListener(this)

        mLayoutBanner = findViewById(R.id.layoutBanner)
        mLayoutBannerText = findViewById(R.id.layoutBannerText)
        mLayoutBannerSwitch = findViewById(R.id.layoutBannerSwitch)
        findViewById<View>(R.id.layoutBannerClose).setOnClickListener {
            mBannerClosed = true
            mLayoutBanner.visibility = View.GONE
        }
        mNetworkBanner = findViewById(R.id.networkBanner)
        findViewById<View>(R.id.networkBannerAllow).setOnClickListener { askLocalNetworkAgain() }
        mUpdateBanner = findViewById(R.id.updateBanner)
        mUpdateBannerText = findViewById(R.id.updateBannerText)
        mUpdateBannerAction = findViewById(R.id.updateBannerAction)
        mUpdateBannerAction.setOnClickListener { actOnUpdate(mUpdateAdvice) }
        findViewById<View>(R.id.updateBannerClose).setOnClickListener {
            AppUpdateCheck.dismiss(mUpdateAdvice)
            mUpdateBanner.visibility = View.GONE
        }

        val lSkin = funcboardSkin()
        findViewById<ComposeView>(R.id.drissKeyboard).setContent {
            Funcboard(mKeyboard, letters = lSkin.letters, functions = lSkin.functions,
                popup = lSkin.popup, cornerRadius = lSkin.cornerRadius,
                keySpacing = lSkin.keySpacing, onVibrate = { App.vibrateKey(it) },
                keyVibrationMs = mKeyVibrationMs.intValue)
        }
        holdFirstDraw()
        setupDrissKeyboard()
        applyDebugExtras(intent)
    }

    /** Runs a load of the keyboard, after those asked before it. */
    private fun loadKeyboard(load: suspend () -> Unit) {
        lifecycleScope.launch { mLoadLock.withLock { load() } }
    }

    /**
     * No frame before the keyboard is there: the touchpad, which takes what the keyboard
     * leaves, would jump when it arrives.
     */
    private fun holdFirstDraw() {
        val lContent = findViewById<View>(android.R.id.content)
        lContent.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (mFirstLoadDone) {
                    lContent.viewTreeObserver.removeOnPreDrawListener(this)
                }
                return mFirstLoadDone
            }
        })
    }

    /** Loads the layout and the panel and plugs them into the keyboard view. */
    private fun setupDrissKeyboard() = loadKeyboard {
        try {
            tryLoading({
                App.showToast(getString(R.string.text_keyboard_load_failed, it.message))
                App.debug(it)
                return@loadKeyboard
            }) {
                // The digit row and the extra characters are always shown, they are not
                // settings. Only the platform is a token.
                val lLoaded = readLayout(wantedLayout())
                mPanelDef = AndroidLayouts.load("panel-special", keyboardSettings())
                keep(lLoaded)
            }
            setKeyboardListener()
            show(mLayoutDef)
            // onResume could not tell: the layout was not known yet
            updateLayoutBanner()
        } finally {
            mFirstLoadDone = true
        }
    }

    private fun setKeyboardListener() {
        mKeyboard.setOnKeyboardListener(object : OnKeyboardListener {
            override fun onCharacter(codePoint: Int, modifiers: Int) {
                App.sendCommandAsync(KeyCommands.character(codePoint, modifiers))
            }

            override fun onSpecialKey(keyName: String, modifiers: Int) {
                val lCommand = KeyCommands.special(keyName, modifiers)
                if (lCommand == null) {
                    App.showToast(getString(R.string.text_key_without_command, keyName))
                    return
                }
                App.sendCommandAsync(lCommand)
            }

            override fun onModifiersAlone(modifiers: Int) {
                App.sendCommandAsync(KeyCommands.modifiersAlone(modifiers))
            }

            override fun onModeKey(keyName: String) {
                when (keyName) {
                    "panel" -> show(mPanelDef)
                    "letters" -> show(mLayoutDef)
                    "symbols" ->
                        if (mSymbolsDef == null) {
                            App.showToast(getString(R.string.text_no_symbols_panel))
                        } else {
                            show(mSymbolsDef)
                        }
                }
            }
        })
    }

    /** The layout the preferences ask for: an id, or LayoutCatalog.SYSTEM. */
    private fun wantedLayout(): String =
        App.getPreferences().getString(PREF_KEYBOARD_LAYOUT, DEFAULT_KEYBOARD_LAYOUT)
            ?: DEFAULT_KEYBOARD_LAYOUT

    /** A layout as read, not shown yet: its file name, its letters, its symbols panel or null. */
    private class LoadedLayout(val id: String, val layout: KeyboardDef, val symbols: KeyboardDef?)

    /**
     * Reads a layout. If the remembered one has left the library (renamed, removed), falls
     * back on the default layout rather than staying without a keyboard.
     */
    private suspend fun readLayout(name: String): LoadedLayout {
        val lSettings = keyboardSettings()
        var lId = if (name == LayoutCatalog.SYSTEM) AndroidLayouts.resolveSystem(this) else name
        val lDef = try {
            AndroidLayouts.load(lId, lSettings)
        } catch (e: LayoutNotFoundException) {
            lId = LayoutCatalog.FALLBACK
            AndroidLayouts.load(lId, lSettings)
        }
        return LoadedLayout(lId, lDef, readSymbols(lDef, lSettings))
    }

    private fun keep(loaded: LoadedLayout) {
        mLayoutId = loaded.id
        mLayoutDef = loaded.layout
        mSymbolsDef = loaded.symbols
    }

    /** Shows a layout just read on the same kind of panel: letters, symbols, special panel. */
    private fun showOnSamePanel(loaded: LoadedLayout) {
        val lOnSymbols = (mShownDef != null) && (mShownDef === mSymbolsDef)
        val lOnPanel = (mShownDef != null) && (mShownDef === mPanelDef)
        keep(loaded)
        if (lOnSymbols && (mSymbolsDef != null)) {
            show(mSymbolsDef)
        } else if (lOnPanel) {
            show(mPanelDef)
        } else {
            show(mLayoutDef)
        }
    }

    /** The "when" tokens of the keyboard files: the platform of the server, nothing else. */
    private fun keyboardSettings(): Set<String> =
        if (mPlatformMac) KeyboardLoader.settingsOf("platformMac") else KeyboardLoader.settingsOf()

    /**
     * The keyboard follows the platform of the server (Command in place of Ctrl on a
     * Mac). Not connected: the last known platform stays, the keyboard does not flicker.
     */
    private fun refreshPlatform() {
        val lServer = App.getServerInfo() ?: return
        val lMac = lServer.platform == AuthenticationCommandResponse.PLATFORM_MACINTOSH
        if (lMac == mPlatformMac) {
            return
        }
        mPlatformMac = lMac
        reloadKeyboard()
    }

    /** Reloads the layout and its symbols with the current tokens, on the same page. */
    private fun reloadKeyboard() = loadKeyboard {
        val lLoaded = tryLoading({
            App.debug(it)
            return@loadKeyboard
        }) { readLayout(wantedLayout()) }
        showOnSamePanel(lLoaded)
    }

    /**
     * Choice of the layout, from the menu: my layouts, then "Others..." -- the
     * whole catalog, where a choice joins my layouts.
     */
    private fun chooseLayout() {
        lifecycleScope.launch {
            val lEntries = tryLoading({
                App.showToast(getString(R.string.text_layout_list_failed, it.message))
                App.debug(it)
                return@launch
            }) { AndroidLayouts.catalog(this@ControlActivity) }

            // the same window as from the settings
            MyLayoutsWindow.show(this@ControlActivity, lEntries, mLayoutId,
                onDottedCircle = { applyDottedCircle() }) { chooseLayout(it) }
        }
    }

    /** A layout chosen by the user: shown, remembered, and among my layouts. */
    private fun chooseLayout(id: String) = loadKeyboard {
        if (applyLayout(id)) {
            App.getPreferences().edit { putString(PREF_KEYBOARD_LAYOUT, id) }
            AndroidLayouts.myLayouts(AndroidLayouts.resolveSystem(this)).add(id)
        }
    }

    /**
     * Reads and shows a layout, with its symbols panel, on the same kind of panel:
     * its letters, its symbols (its letters if it has none), or the special panel.
     */
    private suspend fun applyLayout(name: String): Boolean {
        val lLoaded = tryLoading({
            App.showToast(getString(R.string.text_layout_load_failed, it.message))
            App.debug(it)
            return false
        }) { readLayout(name) }
        showOnSamePanel(lLoaded)
        // Another layout: the warning, closed or not, is about the new one.
        mBannerClosed = false
        updateLayoutBanner()
        return true
    }

    /**
     * Start parameters, for debug builds only: the capture sheet
     * (sources/client/tools/layout-screens/) goes through every layout with them, without
     * touching the phone.
     *
     *   adb shell am start -n boolgasoft.driss/.ui.activity.ControlActivity \
     *       --es layout layout-hindi-hi [--es show symbols|panel] [--ez shift true]
     */
    private fun applyDebugExtras(intent: Intent?) {
        val lDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!lDebuggable || intent == null) {
            return
        }
        // trials of the update notice: another address than GitHub's, kept ("" back to GitHub)
        intent.getStringExtra(AppUpdateCheck.PREF_API)?.let { lApi ->
            App.getPreferences().edit { putString(AppUpdateCheck.PREF_API, lApi) }
            AppUpdateCheck.forget()
            AppUpdateCheck.checkAsync(App.updateApi())
        }
        val lLayout = intent.getStringExtra("layout") ?: return
        loadKeyboard {
            if (applyLayout(lLayout)) {
                show(mLayoutDef)
                val lShow = intent.getStringExtra("show")
                if (lShow == "symbols" && mSymbolsDef != null) {
                    show(mSymbolsDef)
                } else if (lShow == "panel") {
                    show(mPanelDef)
                }
                if (intent.getBooleanExtra("shift", false)) {
                    mKeyboard.lockShift()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyDebugExtras(intent)
    }

    private fun show(def: KeyboardDef?) {
        mShownDef = def
        // The words of special keys (Suppr, Entf...) follow the letters layout, also on
        // its symbols panel and on the special panel, which have no language of their own.
        mKeyboard.show(def, mLayoutDef?.language)
        applyDottedCircle()
    }

    /** The user's choice for the layout shown, its symbols panel included. */
    private fun applyDottedCircle() {
        val lId = mLayoutId ?: return
        mKeyboard.dottedCircle = AndroidLayouts.myLayouts(lId).hasDottedCircle(lId)
    }

    /** The symbols panel of the layout's locale, or null. */
    private suspend fun readSymbols(layout: KeyboardDef, settings: Set<String>): KeyboardDef? {
        val lSymbols = layout.symbols ?: return null
        return tryLoading({
            App.debug(it)
            null
        }) { AndroidLayouts.load(lSymbols, settings) }
    }

    override fun onResume() {
        super.onResume()

        mTouchpadArea.reloadPreferences()
        mLeftLockableButton.reloadPreferences()
        mMiddleLockableButton.reloadPreferences()
        mRightLockableButton.reloadPreferences()
        mKeyboard.settings = DrissSettings.keyboardSettings(App.getPreferences())
        mKeyVibrationMs.intValue = DrissSettings.keyboardVibrationMs(App.getPreferences())
        applyDottedCircle()
        // a layout chosen in the settings; while a load runs, what is shown is not settled
        val lWanted = wantedLayout()
        if (lWanted != LayoutCatalog.SYSTEM && lWanted != mLayoutId && !mLoadLock.isLocked) {
            loadKeyboard { applyLayout(lWanted) }
        }
        App.applyShowWhenLocked(this)
        App.setConnectionEvents(this)
        // Connects only if still in front at the next turn: an activity recreated behind
        // another (the language changed in the settings) goes through onResume and onPause
        // at once, and must not connect for that.
        Handler(Looper.getMainLooper()).post {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && localNetworkAllowed()) {
                App.addCommandReceiver(this)
            }
        }
        // The connection may have changed while away (the app disconnects when hidden).
        refreshServerCharset()
        AppUpdateCheck.addListener(mUpdateListener)
        updateUpdateBanner()
    }

    /** Shows the newer version, if any and not closed: offered, or after some servers. */
    private fun updateUpdateBanner() {
        val lAdvice = AppUpdateCheck.advice(App.connectionNames())
        mUpdateAdvice = lAdvice
        val lText = updateText(this, lAdvice)
        if (lText == null || AppUpdateCheck.isDismissed(lAdvice)) {
            mUpdateBanner.visibility = View.GONE
            return
        }
        mUpdateBannerText.text = lText
        mUpdateBannerAction.setText(if (installable(lAdvice)) R.string.text_install else R.string.text_view)
        mUpdateBannerAction.isEnabled = !AppInstaller.isBusy()
        mUpdateBanner.visibility = View.VISIBLE
    }

    /**
     * From Android 17, an app targeting it reaches the local network, hence the remote
     * computer, only with ACCESS_LOCAL_NETWORK, asked at run time; without it the connection
     * would just time out. Asked once by itself, then from the banner. Before Android 17 the
     * INTERNET permission is enough.
     */
    private fun localNetworkAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < ANDROID_17
            || checkSelfPermission(PERMISSION_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            mNetworkBanner.visibility = View.GONE
            return true
        }
        mNetworkBanner.visibility = View.VISIBLE
        if (!mLocalNetworkAsked) {
            mLocalNetworkAsked = true
            mLocalNetworkRequest.launch(PERMISSION_LOCAL_NETWORK)
        }
        return false
    }

    /** The banner's button: asks again, or, once Android no longer shows the question, opens
     * the app's settings, where the user can allow it. Granted, onResume connects. */
    private fun askLocalNetworkAgain() {
        if (mLocalNetworkToSettings) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)))
        } else {
            mLocalNetworkRequest.launch(PERMISSION_LOCAL_NETWORK)
        }
    }

    override fun onPause() {
        super.onPause()

        App.setConnectionEvents(null)
        App.removeCommandReceiver(this)
        AppUpdateCheck.removeListener(mUpdateListener)
        // the connection ends with the screen: the server releases the buttons held, and what it
        // asked no longer stands
        unlockMouseButtons()
        mSecurityDialog?.dismiss()
        mSecurityDialog = null
    }

    /** The mouse buttons shown up again, without a word to the server: it releases them itself. */
    private fun unlockMouseButtons() {
        mHeldSignHandler.removeCallbacksAndMessages(null)
        for (lButton in listOf(mLeftLockableButton, mMiddleLockableButton, mRightLockableButton)) {
            lButton.setUnlocked()
            lButton.isPressed = false
        }
    }

    override fun connectionLost() = unlockMouseButtons()

    /**
     * While a mouse button is locked, a move of (0, 0) now and then: the server takes silence for
     * a lost connection, and releases the button (a connection cut by the Wi-Fi tells it nothing).
     */
    private fun giveHeldSigns() {
        mHeldSignHandler.removeCallbacksAndMessages(null)
        if (mLeftLockableButton.isLocked || mMiddleLockableButton.isLocked || mRightLockableButton.isLocked) {
            App.sendCommandAsync(MouseMoveCommand(0, 0))
            mHeldSignHandler.postDelayed(::giveHeldSigns, HELD_SIGN_MS)
        }
    }

    override fun receiveCommand(command: BaseCommand) {
        // Called from the connection thread.
        if (command is AuthenticationCommandResponse) {
            // a new connection (the last one lost, this screen still shown): nothing is held
            runOnUiThread { unlockMouseButtons() }
        }
        if (command is AuthenticationCommandResponse || command is CharsetCommand) {
            runOnUiThread { refreshServerCharset() }
        }
    }

    /**
     * Dims the keys the server cannot type, and tells when the chosen layout is hardly
     * typable on that PC. Nothing changes when the server does not say (older protocol).
     */
    private fun refreshServerCharset() {
        val lCharset = App.getServerCharset()

        refreshPlatform()

        mKeyboard.setAvailableCharacters(lCharset)
        mKeyboard.setImeSwitch(ServerKeyboard.imeSwitchSign(App.getServerImeMode()))
        if (lCharset !== mBannerCharset) {
            // A new list (new connection, new keyboard map): a closed banner may come back.
            mBannerCharset = lCharset
            mBannerClosed = false
        }
        updateLayoutBanner()
    }

    /**
     * When less than a quarter of the letters of the layout are typable -- the remote
     * computer changed input language, not only AZERTY / QWERTY -- suggests the
     * layout the server types best, or takes one of my layouts with "follow the remote
     * computer" (see LayoutAdvice).
     */
    private fun updateLayoutBanner() {
        val lCharset = App.getServerCharset()
        val lKeys = App.getServerKeys()
        val lAuto = App.getPreferences().getBoolean(PREF_LAYOUT_AUTO_SWITCH, false)
        val lLayoutId = mLayoutId
        val lRequest = ++mBannerRequest

        val lAdvice = LayoutAdvice.precheck(lCharset, lLayoutId, mBannerClosed)
        if (lAdvice != null) {
            showLayoutAdvice(lAdvice)
            return
        }
        // Reading every layout takes a moment: off the UI thread.
        lifecycleScope.launch {
            tryLoading({ App.debug(it) }) {
                val lCoverage = withContext(Dispatchers.Default) {
                    val lCatalog = AndroidLayouts.catalog(this@ControlActivity)
                    val lPhone = AndroidLayouts.deviceLayout(lCatalog)
                    // precheck answers when the list or the layout is missing
                    LayoutAdvice.coverage(lCatalog, AndroidLayouts.coverageLoader,
                        { lPhone }, lLayoutId!!, lCharset!!, lKeys, AndroidLayouts.myLayouts(lPhone).get())
                }
                if (lRequest == mBannerRequest) {
                    showLayoutAdvice(LayoutAdvice.decide(lCoverage, lAuto, mBannerClosed))
                }
            }
        }
    }

    private fun showLayoutAdvice(advice: LayoutAdvice.Advice) {
        when (advice) {
            is LayoutAdvice.Advice.Switch -> {
                mLayoutBanner.visibility = View.GONE
                loadKeyboard {
                    if (applyLayout(advice.id)) {
                        App.getPreferences().edit { putString(PREF_KEYBOARD_LAYOUT, advice.id) }
                    }
                }
            }
            LayoutAdvice.Advice.NoMap -> {
                mLayoutBannerText.setText(R.string.text_layout_no_map)
                mLayoutBannerSwitch.visibility = View.GONE
                mLayoutBanner.visibility = View.VISIBLE
            }
            is LayoutAdvice.Advice.Suggest -> {
                mLayoutBannerText.text = getString(R.string.text_layout_switch,
                    advice.current.label, advice.best.label)
                mLayoutBannerSwitch.visibility = View.VISIBLE
                mLayoutBannerSwitch.setOnClickListener {
                    mLayoutBanner.visibility = View.GONE
                    chooseLayout(advice.best.id)
                }
                mLayoutBanner.visibility = View.VISIBLE
            }
            is LayoutAdvice.Advice.Unsupported -> {
                mLayoutBannerText.text = getString(R.string.text_layout_unsupported,
                    advice.current.label)
                mLayoutBannerSwitch.visibility = View.GONE
                mLayoutBanner.visibility = View.VISIBLE
            }
            LayoutAdvice.Advice.Hidden -> mLayoutBanner.visibility = View.GONE
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        super.onCreateOptionsMenu(menu)

        menu.add(Menu.NONE, CONNECTIONS_MENU_ITEM_ID, Menu.NONE, getString(R.string.text_remote_computers))
        menu.add(Menu.NONE, SETTINGS_MENU_ITEM_ID, Menu.NONE, getString(R.string.text_settings))
        menu.add(Menu.NONE, SHOW_SERVER_UI_MENU_ITEM_ID, Menu.NONE, getString(R.string.text_server_to_front))
        menu.add(Menu.NONE, CHOOSE_LAYOUT_MENU_ITEM_ID, Menu.NONE, getString(R.string.text_my_layouts))
        menu.add(Menu.NONE, ADD_PHONE_MENU_ITEM_ID, Menu.NONE, getString(R.string.text_add_phone))

        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            CONNECTIONS_MENU_ITEM_ID -> startActivity(Intent(this, ConnectionListActivity::class.java))
            SETTINGS_MENU_ITEM_ID -> startActivity(Intent(this, GeneralSettingsActivity::class.java))
            SHOW_SERVER_UI_MENU_ITEM_ID -> App.sendCommandAsync(ServerUIVisibilityCommand(true))
            CHOOSE_LAYOUT_MENU_ITEM_ID -> chooseLayout()
            ADD_PHONE_MENU_ITEM_ID -> App.openPairingForAnotherPhone()
        }

        return true
    }

    override fun askPairingCode(computer: String, note: String?) {
        if (isFinishing) {
            App.cancelPairing()
            return
        }
        mSecurityDialog?.dismiss()
        val lCode = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            // the code in ASCII digits, as the computer shows it
            textDirection = View.TEXT_DIRECTION_LTR
            hint = "123456"
        }
        val lMargin = (resources.displayMetrics.density * 20).toInt()
        val lFrame = LinearLayout(this).apply {
            setPadding(lMargin, 0, lMargin, 0)
            addView(lCode, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        var lSubmitted = false
        val lMessage = getString(R.string.text_pairing_prompt)
        mSecurityDialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.text_pairing_title, computer))
            .setMessage(if (note == null) lMessage else note + "\n\n" + lMessage)
            .setView(lFrame)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lSubmitted = true
                // spaces typed as on the computer ("123 456") are dropped
                App.submitPairingCode(lCode.text.toString().filter { it in '0'..'9' })
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setOnDismissListener {
                if (!lSubmitted) {
                    App.cancelPairing()
                }
            }
            .show()
        lCode.requestFocus()
    }

    override fun serverKeyChanged(entry: ConnectPref) {
        if (isFinishing) {
            return
        }
        mSecurityDialog?.dismiss()
        mSecurityDialog = AlertDialog.Builder(this)
            .setTitle(R.string.text_server_key_changed_title)
            .setMessage(getString(R.string.text_server_key_changed, entry.name))
            .setPositiveButton(R.string.text_pair_again) { _, _ -> App.forgetServerKey(entry) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** The mouse button a view stands for. */
    private fun buttonCodeOf(view: View): Byte = when (view) {
        findViewById<View>(R.id.middleMouseButton) -> MouseButtonCommand.BUTTON_MIDDLE
        findViewById<View>(R.id.rightMouseButton) -> MouseButtonCommand.BUTTON_RIGHT
        else -> MouseButtonCommand.BUTTON_LEFT
    }

    /** Ctrl, Alt, Meta and Shift armed on the keyboard, as the protocol's flags. */
    private fun armedModifiers(): Int = KeyCommands.protocolModifiers(mKeyboard.armedModifiers())

    /** A click, or a double click, with the armed modifiers (Ctrl + click), released then. */
    private fun sendClick(button: Byte, state: Byte) {
        App.sendCommandAsync(MouseButtonCommand(button, state, armedModifiers()))
        mKeyboard.consumeModifiers()
    }

    override fun onTouchpadEvent(view: View, event: TouchpadEvent) {
        val lIsFromTouchpadArea = view === findViewById<View>(R.id.touchpadArea)

        when (event.state) {
            TouchpadEvent.STATE_MOVE -> {
                if (!lIsFromTouchpadArea) {
                    return
                }
                App.sendCommandAsync(MouseMoveCommand(event.moveX, event.moveY))
            }

            TouchpadEvent.STATE_DOWN -> {
                // noop
            }

            TouchpadEvent.STATE_LONG_DOWN -> {
                if (lIsFromTouchpadArea) {
                    return
                }
                App.sendCommandAsync(MouseButtonCommand(buttonCodeOf(view), MouseButtonCommand.STATE_DOWN))
                giveHeldSigns()
                App.vibrate()
            }

            TouchpadEvent.STATE_UP -> {
                if (lIsFromTouchpadArea) {
                    return
                }
                if ((view as LockableButton).isPressed) {
                    // up event after long press
                    return
                }
                App.vibrate()
            }

            TouchpadEvent.STATE_SINGLE_TAP -> App.vibrate()

            TouchpadEvent.STATE_SINGLE_TAP_CONFIRMED, TouchpadEvent.STATE_DOUBLE_TAP -> {
                var lLockedButtonFound = false
                if (mLeftLockableButton.isPressed) {
                    lLockedButtonFound = true
                    App.sendCommandAsync(MouseButtonCommand(MouseButtonCommand.BUTTON_LEFT, MouseButtonCommand.STATE_UP))
                    mLeftLockableButton.setUnlocked()
                    mLeftLockableButton.isPressed = false
                }
                if (mMiddleLockableButton.isPressed) {
                    lLockedButtonFound = true
                    App.sendCommandAsync(MouseButtonCommand(MouseButtonCommand.BUTTON_MIDDLE, MouseButtonCommand.STATE_UP))
                    mMiddleLockableButton.setUnlocked()
                    mMiddleLockableButton.isPressed = false
                }
                if (mRightLockableButton.isPressed) {
                    lLockedButtonFound = true
                    App.sendCommandAsync(MouseButtonCommand(MouseButtonCommand.BUTTON_RIGHT, MouseButtonCommand.STATE_UP))
                    mRightLockableButton.setUnlocked()
                    mRightLockableButton.isPressed = false
                }
                if (lLockedButtonFound) {
                    return
                }
                val lMouseCmdCode = if (event.state == TouchpadEvent.STATE_DOUBLE_TAP) {
                    MouseButtonCommand.STATE_DBLCLICK
                } else {
                    MouseButtonCommand.STATE_CLICK
                }
                sendClick(buttonCodeOf(view), lMouseCmdCode)
            }

            TouchpadEvent.STATE_TWO_FINGER_TAP -> {
                // a button held (drag and drop) stays so: two fingers there are an accident
                if (mLeftLockableButton.isPressed || mMiddleLockableButton.isPressed || mRightLockableButton.isPressed) {
                    return
                }
                sendClick(MouseButtonCommand.BUTTON_RIGHT, MouseButtonCommand.STATE_CLICK)
                App.vibrate()
            }

            TouchpadEvent.STATE_VERTICAL_WHEEL -> {
                if (!lIsFromTouchpadArea) {
                    return
                }
                // Ctrl armed: it zooms, for the whole gesture
                App.sendCommandAsync(MouseWheelCommand(event.wheelAmount, armedModifiers()))
            }

            TouchpadEvent.STATE_WHEEL_END -> mKeyboard.consumeModifiers()
        }
    }

    private companion object {
        const val CONNECTIONS_MENU_ITEM_ID = 1
        const val SETTINGS_MENU_ITEM_ID = 2
        const val SHOW_SERVER_UI_MENU_ITEM_ID = 3
        const val CHOOSE_LAYOUT_MENU_ITEM_ID = 5
        const val ADD_PHONE_MENU_ITEM_ID = 6

        const val PREF_KEYBOARD_LAYOUT = DrissSettings.KEYBOARD_LAYOUT

        /** Between two signs of life while a mouse button is locked; the server waits for three. */
        const val HELD_SIGN_MS = 3_000L

        /** Android 17 (API 37). The names, as strings: they exist only from that API on. */
        const val ANDROID_17 = 37
        const val PERMISSION_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
        /** By default, the layout follows the language of the phone. */
        const val DEFAULT_KEYBOARD_LAYOUT = LayoutCatalog.SYSTEM
        /** "Follow the PC": switch alone to one of my layouts when the PC changes script. */
        const val PREF_LAYOUT_AUTO_SWITCH = "layout_auto_switch"
    }
}

