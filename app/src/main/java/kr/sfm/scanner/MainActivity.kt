package kr.sfm.scanner

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import kr.sfm.scanner.data.InputMethod
import kr.sfm.scanner.data.WorkType
import kr.sfm.scanner.scan.ScannerInput
import kr.sfm.scanner.ui.BoxesScreen
import kr.sfm.scanner.ui.EntrySheet
import kr.sfm.scanner.ui.ExportScreen
import kr.sfm.scanner.ui.ImportScreen
import kr.sfm.scanner.ui.RecordsScreen
import kr.sfm.scanner.ui.ScanScreen
import kr.sfm.scanner.ui.SfmTheme
import kr.sfm.scanner.ui.StartScreen

class MainActivity : ComponentActivity() {

    private lateinit var app: AppState
    private lateinit var scannerInput: ScannerInput
    private var deviceListener: InputManager.InputDeviceListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = AppState(applicationContext)
        scannerInput = ScannerInput { code ->
            if (app.session != null && app.entry == null) app.record(code, InputMethod.SCANNER)
        }
        deviceListener = ScannerInput.watch(this) { app.updateScannerConnected(it) }
        handleShare(intent)

        setContent {
            SfmTheme {
                var cameraGranted by remember {
                    mutableStateOf(ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { cameraGranted = it }
                LaunchedEffect(app.screen) {
                    if (app.screen == Screen.SCAN && !cameraGranted) permission.launch(Manifest.permission.CAMERA)
                }
                // 스캔 중에는 화면을 켜 둠, 주머니 모드면 밝기 최저
                LaunchedEffect(app.screen, app.pocketMode) {
                    if (app.screen == Screen.SCAN) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    val lp = window.attributes
                    lp.screenBrightness = if (app.pocketMode && app.screen == Screen.SCAN) 0.01f
                    else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = lp
                }
                LaunchedEffect(app.toast) {
                    app.toast?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show(); app.toast = null }
                }

                Box(Modifier.fillMaxSize().systemBarsPadding()) {
                    val screen = if (app.session == null) Screen.START else app.screen
                    when (screen) {
                        Screen.START -> StartScreen(app)
                        Screen.SCAN -> ScanScreen(app, cameraGranted) { permission.launch(Manifest.permission.CAMERA) }
                        Screen.BOXES -> BoxesScreen(app)
                        Screen.RECORDS -> RecordsScreen(app)
                        Screen.IMPORT -> ImportScreen(app)
                        Screen.EXPORT -> ExportScreen(app)
                    }
                    app.entry?.let { EntrySheet(app, it) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** 카톡·메일·파일 앱에서 공유로 받은 대조 목록 */
    private fun handleShare(intent: Intent?) {
        intent ?: return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_SEND -> streamUri(intent)
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        val text = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        if (uri == null && text.isNullOrBlank()) return
        if (app.session == null) {
            val prefs = getSharedPreferences("start", Context.MODE_PRIVATE)
            app.newSession(WorkType.OUTBOUND, prefs.getString("worker", "").orEmpty(), prefs.getString("place", "").orEmpty(), true)
        }
        if (uri != null) {
            app.pendingImportUri = uri
        } else if (text != null) {
            val r = kr.sfm.scanner.io.ExpectedImport.fromText(text, "공유받은 글")
            if (r.lines.isNotEmpty()) { app.setExpected(r.lines, r.source); app.toast = "대조 목록 저장: ${r.kinds}종 · ${r.total}개" }
        }
        app.screen = Screen.IMPORT
    }

    @Suppress("DEPRECATION")
    private fun streamUri(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)

    /** 블루투스 스캐너(키보드 방식) 입력을 입력칸보다 먼저 가로챔 */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::app.isInitialized && app.screen == Screen.SCAN && app.entry == null && app.session != null) {
            if (scannerInput.handle(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        deviceListener?.let { (getSystemService(Context.INPUT_SERVICE) as InputManager).unregisterInputDeviceListener(it) }
        app.feedback.release()
        super.onDestroy()
    }
}
