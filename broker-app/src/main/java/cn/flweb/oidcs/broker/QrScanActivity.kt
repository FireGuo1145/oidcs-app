package cn.flweb.oidcs.broker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiToastHost
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiToastState
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiMaterialsScope
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 网页扫码快速登录扫码页：扫描网页端生成的 oidcs-broker://login?login_token=... 二维码，
 * 随后跳转到网页登录确认页；确认后由网页端自动完成登录并跳转。
 */
class QrScanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val controller = remember { ThemeController(ColorSchemeMode.MonetSystem) }
            MochiTheme(controller = controller) {
                MochiMaterialsScope(MochiMaterials()) {
                    QrScanScreen(
                        onClose = { finish() },
                        onQrMatched = { rawUri ->
                            startActivity(
                                Intent(this, BrokerAuthorizeActivity::class.java).apply {
                                    action = Intent.ACTION_VIEW
                                    data = Uri.parse(rawUri)
                                },
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun QrScanScreen(
    onClose: () -> Unit,
    onQrMatched: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val toast = rememberMochiToastState()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val handled = remember { AtomicBoolean(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching { InputImage.fromFilePath(context, uri) }
            .onSuccess { inputImage ->
                scanner.process(inputImage)
                    .addOnSuccessListener { barcodes ->
                        val matched = barcodes
                            .mapNotNull { it.rawValue?.trim() }
                            .firstOrNull { it.startsWith("oidcs-broker://login") }
                        if (matched != null) {
                            if (handled.compareAndSet(false, true)) {
                                onQrMatched(matched)
                            }
                        } else {
                            toast.show("未在图片中识别到有效的登录二维码")
                        }
                    }
                    .addOnFailureListener {
                        toast.show("图片二维码识别失败")
                    }
            }
            .onFailure {
                toast.show("无法读取所选图片")
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            scanner.close()
            analyzerExecutor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener(
                        {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                val mediaImage = imageProxy.image
                                if (mediaImage == null || handled.get()) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                val image = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees,
                                )
                                scanner.process(image)
                                    .addOnSuccessListener { barcodes ->
                                        for (barcode in barcodes) {
                                            val raw = barcode.rawValue?.trim().orEmpty()
                                            if (raw.startsWith("oidcs-broker://login")) {
                                                if (handled.compareAndSet(false, true)) {
                                                    previewView.post { onQrMatched(raw) }
                                                }
                                                break
                                            }
                                        }
                                    }
                                    .addOnCompleteListener { imageProxy.close() }
                            }
                            runCatching {
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis,
                                )
                            }
                        },
                        ContextCompat.getMainExecutor(ctx),
                    )
                    previewView
                },
            )

            // 居中扫码框与说明
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(236.dp)
                        .border(2.dp, Color.White.copy(alpha = 0.85f), MochiRoundedRectangle(24.dp)),
                )
                Text(
                    text = "对准网页端「风梨通行证」登录二维码",
                    style = MochiTheme.textStyles.subhead,
                    color = Color.White,
                )
            }
        } else {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MochiLucideIcon("camera-off", size = 40.dp, tint = Color.White)
                Text("需要相机权限才能扫码登录网页", style = MochiTheme.textStyles.body, color = Color.White)
                MochiButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("授予相机权限")
                }
                MochiButton(
                    onClick = { pickImageLauncher.launch("image/*") },
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text("从相册选择二维码")
                }
            }
        }

        // 底部相册选图快捷按钮
        if (hasPermission) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp),
            ) {
                MochiButton(
                    onClick = { pickImageLauncher.launch("image/*") },
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text("从相册选择二维码")
                }
            }
        }

        // 顶部返回栏与相册按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MochiBarIconButton(
                onClick = onClose,
                modifier = Modifier.semantics { contentDescription = "关闭" },
            ) {
                MochiLucideIcon("x")
            }
            Text(
                text = "扫一扫",
                style = MochiTheme.textStyles.navTitle,
                color = Color.White,
            )
            Spacer(Modifier.weight(1f))
            MochiBarIconButton(
                onClick = { pickImageLauncher.launch("image/*") },
                modifier = Modifier.semantics { contentDescription = "从相册选择" },
            ) {
                MochiLucideIcon("image")
            }
        }

        MochiToastHost(toast)
    }
}
