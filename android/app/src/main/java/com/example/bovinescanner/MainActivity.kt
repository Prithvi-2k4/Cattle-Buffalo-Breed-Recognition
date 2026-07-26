package com.example.bovinescanner

import android.Manifest
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.accompanist.permissions.*
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private lateinit var bovineClassifier: BovineClassifier

    @OptIn(ExperimentalPermissionsApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bovineClassifier = BovineClassifier(this)

        setContent {
            MaterialTheme {
                var currentScreen by remember { mutableStateOf<Screen>(Screen.Scanner) }

                when (val screen = currentScreen) {
                    is Screen.Scanner -> {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            val cameraPermissionState = rememberPermissionState(Manifest.permission.CAMERA)
                            val locationPermissionState = rememberPermissionState(Manifest.permission.ACCESS_COARSE_LOCATION)

                            if (cameraPermissionState.status.isGranted) {
                                LaunchedEffect(Unit) {
                                    if (!locationPermissionState.status.isGranted) {
                                        locationPermissionState.launchPermissionRequest()
                                    }
                                }
                                CameraScreen(
                                    classifier = bovineClassifier,
                                    locationPermissionGranted = locationPermissionState.status.isGranted,
                                    onBreedSelected = { breedKey -> currentScreen = Screen.BreedDetail(breedKey) },
                                    onOpenSettings = { currentScreen = Screen.Settings },
                                    onOpenAbout = { currentScreen = Screen.About }
                                )
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text("Camera permission is required for cattle recognition.")
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Button(onClick = { cameraPermissionState.launchPermissionRequest() }) {
                                        Text("Grant Permission")
                                    }
                                }
                            }
                        }
                    }
                    is Screen.BreedDetail -> {
                        BreedDetailScreen(
                            breedKey = screen.breedKey,
                            onBack = { currentScreen = Screen.Scanner },
                            onNavigateToBreed = { breedKey -> currentScreen = Screen.BreedDetail(breedKey) }
                        )
                    }
                    is Screen.Settings -> {
                        SettingsScreen(onBack = { currentScreen = Screen.Scanner })
                    }
                    is Screen.About -> {
                        AboutScreen(onBack = { currentScreen = Screen.Scanner })
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        bovineClassifier.close()
    }
}

sealed class Screen {
    object Scanner : Screen()
    data class BreedDetail(val breedKey: String) : Screen()
    object Settings : Screen()
    object About : Screen()
}

// ============================================================
// CAMERA SCREEN
// ============================================================

@Composable
fun CameraScreen(
    classifier: BovineClassifier,
    locationPermissionGranted: Boolean,
    onBreedSelected: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var predictions by remember { mutableStateOf<List<Pair<String, Float>>>(emptyList()) }
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }

    var isFrozen by remember { mutableStateOf(false) }
    val captureRequested = remember { java.util.concurrent.atomic.AtomicBoolean(false) }

    val locationHelper = remember { LocationHelper(context) }
    var userState by remember { mutableStateOf(locationHelper.getCachedState()) }

    LaunchedEffect(locationPermissionGranted) {
        if (locationPermissionGranted) {
            locationHelper.fetchAndCacheState { state -> userState = state }
        }
    }

    var galleryPredictions by remember { mutableStateOf<List<Pair<String, Float>>?>(null) }
    var showGalleryResults by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            try {
                val inputStream = context.contentResolver.openInputStream(it)
                val bitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                if (bitmap != null) {
                    val results = classifier.predict(bitmap, 0)
                    galleryPredictions = results
                    showGalleryResults = true
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    val displayPredictions = predictions

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)

                cameraProviderFuture.addListener({
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }

                    val imageAnalyzer = ImageAnalysis.Builder()
                        .setTargetResolution(Size(480, 480))
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { analysis ->
                            analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                if (captureRequested.getAndSet(false)) {
                                    val bitmap = imageProxy.toBitmap()
                                    val rotation = imageProxy.imageInfo.rotationDegrees
                                    val results = classifier.predict(bitmap, rotation)
                                    predictions = results
                                    isFrozen = true
                                }
                                imageProxy.close()
                            }
                        }

                    try {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            imageAnalyzer
                        )
                    } catch (exc: Exception) {
                        exc.printStackTrace()
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )

        // Settings + About icons (top left)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 4.dp, top = 36.dp)
        ) {
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
            }
            IconButton(onClick = onOpenAbout) {
                Icon(Icons.Default.Info, contentDescription = "About", tint = Color.White)
            }
        }

        // Gallery button (top right)
        FloatingActionButton(
            onClick = { galleryLauncher.launch("image/*") },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .padding(top = 32.dp),
            containerColor = Color.Black.copy(alpha = 0.7f),
            contentColor = Color.White
        ) {
            Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = "Pick from Gallery")
        }

        // Results card — only shown after a capture
        if (isFrozen && displayPredictions.isNotEmpty() && !showGalleryResults) {
            ResultsCard(
                predictions = displayPredictions,
                title = if (isFrozen) "Scan Result" else "Live Breed Recognition",
                userState = userState,
                onBreedTap = { breedKey ->
                    if (!breedKey.startsWith("Scanning") && !breedKey.startsWith("Please")) {
                        onBreedSelected(breedKey)
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 104.dp)
            )
        }

        // Shutter / Scan Again button
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
        ) {
            if (!isFrozen) {
                Button(
                    onClick = {
                        classifier.reset()
                        captureRequested.set(true)
                    },
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4CAF50))
                    )
                }
            } else {
                Button(
                    onClick = {
                        isFrozen = false
                        predictions = emptyList()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4CAF50))
                ) {
                    Text("Scan Again", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (showGalleryResults && galleryPredictions != null) {
            GalleryResultsDialog(
                predictions = galleryPredictions!!,
                onDismiss = { showGalleryResults = false },
                onBreedTap = { breedKey ->
                    showGalleryResults = false
                    if (!breedKey.startsWith("Scanning") && !breedKey.startsWith("Please")) {
                        onBreedSelected(breedKey)
                    }
                }
            )
        }
    }
}

// ============================================================
// RESULTS CARD
// ============================================================

@Composable
fun ResultsCard(
    predictions: List<Pair<String, Float>>,
    title: String,
    userState: String?,
    onBreedTap: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val filteredPredictions = predictions.filter { (breed, confidence) ->
        breed.startsWith("Scanning") || breed.startsWith("Please") || breed.isEmpty() || confidence >= 0.05f
    }

    val topBreed = filteredPredictions.firstOrNull()?.first ?: ""
    val topBreedInfo = BreedDatabase.getBreedInfo(topBreed)
    val regionalHint = if (topBreedInfo?.isGroup == true && userState != null) {
        topBreedInfo.regionalHints?.get(userState)
    } else null

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.7f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            filteredPredictions.forEach { (breed, confidence) ->
                val isRealPrediction = !breed.startsWith("Scanning") && !breed.startsWith("Please") && breed.isNotEmpty()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (isRealPrediction) Modifier.clickable { onBreedTap(breed) }
                            else Modifier
                        )
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = breed.replace("_", " ")
                            .split(" ")
                            .joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } },
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    if (confidence > 0f) {
                        val percentage = (confidence * 100).toInt()
                        Text(
                            text = "$percentage%",
                            color = Color.LightGray,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        val barColor = when {
                            confidence >= 0.70f -> Color(0xFF4CAF50)
                            confidence >= 0.40f -> Color(0xFFFFC107)
                            else -> Color(0xFFFF5722)
                        }
                        LinearProgressIndicator(
                            progress = { confidence },
                            modifier = Modifier.weight(1f),
                            color = barColor,
                            trackColor = Color.DarkGray
                        )
                    }
                    if (isRealPrediction) {
                        Text(
                            text = " →",
                            color = Color(0xFF90CAF9),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }

            if (regionalHint != null && userState != null) {
                Text(
                    text = "📍 Based on your location ($userState), most likely: $regionalHint",
                    color = Color(0xFF81D4FA),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            val hasRealPredictions = filteredPredictions.any {
                !it.first.startsWith("Scanning") && !it.first.startsWith("Please") && it.first.isNotEmpty()
            }
            if (hasRealPredictions) {
                Text(
                    text = "Tap a breed to view details",
                    color = Color(0xFF90CAF9),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun GalleryResultsDialog(
    predictions: List<Pair<String, Float>>,
    onDismiss: () -> Unit,
    onBreedTap: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Gallery Image Results", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                predictions.forEach { (breed, confidence) ->
                    val isReal = !breed.startsWith("Scanning") && !breed.startsWith("Please") && breed.isNotEmpty()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (isReal) Modifier.clickable { onBreedTap(breed) }
                                else Modifier
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = breed.replace("_", " ")
                                .split(" ")
                                .joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } },
                            modifier = Modifier.weight(1f),
                            fontWeight = if (isReal) FontWeight.Medium else FontWeight.Normal
                        )
                        if (confidence > 0f) {
                            Text(text = "${(confidence * 100).toInt()}%", color = Color.Gray)
                        }
                        if (isReal) {
                            Text(
                                text = " →",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                val hasReal = predictions.any {
                    !it.first.startsWith("Scanning") && !it.first.startsWith("Please") && it.first.isNotEmpty()
                }
                if (hasReal) {
                    Text(
                        text = "Tap a breed to view details",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(top = 12.dp)
                            .fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

// ============================================================
// BREED DETAIL SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreedDetailScreen(
    breedKey: String,
    onBack: () -> Unit,
    onNavigateToBreed: (String) -> Unit = {}
) {
    val breedInfo = BreedDatabase.getBreedInfo(breedKey)

    val displayName = breedKey.replace("_", " ")
        .split(" ")
        .joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(displayName) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF2E7D32),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { paddingValues ->
        if (breedInfo != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .background(Color(0xFFF5F5F5))
            ) {
                // Header Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = breedInfo.name,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1B5E20),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (breedInfo.species == "Cattle") Color(0xFF2196F3) else Color(0xFFFF9800)
                            ) {
                                Text(
                                    text = breedInfo.species,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = breedInfo.description,
                            fontSize = 15.sp,
                            color = Color(0xFF424242),
                            lineHeight = 22.sp
                        )

                        // Group info section
                        if (breedInfo.isGroup && breedInfo.groupMembers != null) {
                            Spacer(modifier = Modifier.height(12.dp))

                            if (breedInfo.groupNote != null) {
                                Card(
                                    shape = RoundedCornerShape(8.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
                                ) {
                                    Row(modifier = Modifier.padding(12.dp)) {
                                        Text(text = "ℹ️ ", fontSize = 16.sp)
                                        Text(
                                            text = breedInfo.groupNote,
                                            fontSize = 13.sp,
                                            color = Color(0xFF795548),
                                            lineHeight = 18.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "This group includes:",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = Color(0xFF2E7D32)
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            breedInfo.groupMembers.forEach { member ->
                                val memberKey = member.lowercase()
                                    .replace(' ', '_')
                                    .replace('-', '_')
                                val memberInfo = BreedDatabase.getBreedInfo(memberKey)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .then(
                                            if (memberInfo != null && memberKey != breedKey)
                                                Modifier.clickable { onNavigateToBreed(memberKey) }
                                            else Modifier
                                        )
                                        .padding(vertical = 4.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(text = "• ", color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
                                    Text(text = member, fontSize = 14.sp, color = Color(0xFF1565C0))
                                    if (memberInfo != null && memberKey != breedKey) {
                                        Text(text = " →", color = Color(0xFF90CAF9), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Facts Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    QuickFactCard(label = "Lifespan", value = breedInfo.lifespan, color = Color(0xFF4CAF50), modifier = Modifier.weight(1f))
                    QuickFactCard(label = "Weight", value = breedInfo.averageWeight, color = Color(0xFF2196F3), modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.height(12.dp))

                DetailSection(title = "Origin", icon = "📍", content = breedInfo.origin)
                DetailSection(title = "Milk Yield", icon = "🥛", content = breedInfo.milkYield)
                DetailSection(title = "Temperament", icon = "🐄", content = breedInfo.temperament)
                DetailListSection(title = "Physical Traits", icon = "🔍", items = breedInfo.traits)
                DetailListSection(title = "Primary Uses", icon = "⚙️", items = breedInfo.uses)

                Spacer(modifier = Modifier.height(24.dp))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(text = "🐄", fontSize = 64.sp)
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = displayName, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Breed information is not yet available in the database.",
                    fontSize = 16.sp,
                    color = Color.Gray,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ============================================================
// SETTINGS SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val locationHelper = remember { LocationHelper(context) }
    var isManual by remember { mutableStateOf(locationHelper.isManualOverride()) }
    var selectedState by remember { mutableStateOf(locationHelper.getCachedState() ?: "") }
    var dropdownExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF2E7D32),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "📍  Region for Breed Hints",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF2E7D32)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "When a merged breed group is detected, the app can suggest the most likely breed based on your region.",
                        fontSize = 13.sp,
                        color = Color(0xFF616161),
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Use manual region", fontSize = 14.sp)
                        Switch(
                            checked = isManual,
                            onCheckedChange = { checked ->
                                isManual = checked
                                if (!checked) {
                                    val prefs = context.getSharedPreferences("bovine_prefs", android.content.Context.MODE_PRIVATE)
                                    prefs.edit().putBoolean("manual_override", false).apply()
                                }
                            }
                        )
                    }

                    if (isManual) {
                        Spacer(modifier = Modifier.height(12.dp))
                        ExposedDropdownMenuBox(
                            expanded = dropdownExpanded,
                            onExpandedChange = { dropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = selectedState.ifEmpty { "Select your state" },
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("State") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor()
                            )
                            ExposedDropdownMenu(
                                expanded = dropdownExpanded,
                                onDismissRequest = { dropdownExpanded = false }
                            ) {
                                LocationHelper.INDIAN_STATES.forEach { state ->
                                    DropdownMenuItem(
                                        text = { Text(state) },
                                        onClick = {
                                            selectedState = state
                                            locationHelper.setManualState(state)
                                            dropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ============================================================
// ABOUT SCREEN
// ============================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF2E7D32),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .background(Color(0xFFF5F5F5))
                .padding(16.dp)
        ) {
            // App identity
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2E7D32))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(text = "🐄", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = "BovineScanner", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(text = "V6 — 85.15% accuracy on 74 breeds", fontSize = 13.sp, color = Color(0xFFA5D6A7))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "AI-powered breed identification for Indian cattle and buffalo. Works online and completely offline.",
                        fontSize = 14.sp,
                        color = Color(0xFFC8E6C9),
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Tips
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = " Tips for Best Results", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                    Spacer(modifier = Modifier.height(10.dp))
                    listOf(
                        "Point camera at the animal from the side for best results",
                        "Ensure good lighting — avoid backlighting",
                        "The model works best with a single animal in frame",
                        "For merged breed groups, enable location for regional disambiguation",
                        "Use the shutter button to freeze a frame for easier tapping"
                    ).forEach { tip ->
                        Row(modifier = Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                            Text(text = "•  ", color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
                            Text(text = tip, fontSize = 13.sp, color = Color(0xFF424242), lineHeight = 19.sp)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Model info
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Model & Dataset", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
                    Spacer(modifier = Modifier.height(8.dp))
                    InfoRow(label = "Architecture", value = "EfficientNet-V2-M")
                    InfoRow(label = "Training images", value = "8,706")
                    InfoRow(label = "Breeds", value = "74 Indian cattle & buffalo breeds")
                    InfoRow(label = "Dataset", value = "Indian Cattle and Buffalo Breeds (Kaggle)")
                    InfoRow(label = "Inference", value = "On-device TFLite — fully offline")
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Text(text = "$label: ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF424242))
        Text(text = value, fontSize = 13.sp, color = Color(0xFF616161))
    }
}

// ============================================================
// SHARED COMPONENTS
// ============================================================

@Composable
fun QuickFactCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = label, fontSize = 12.sp, color = Color.Gray, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun DetailSection(title: String, icon: String, content: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "$icon  $title", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = content, fontSize = 14.sp, color = Color(0xFF424242), lineHeight = 20.sp)
        }
    }
}

@Composable
fun DetailListSection(title: String, icon: String, items: List<String>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "$icon  $title", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32))
            Spacer(modifier = Modifier.height(8.dp))
            items.forEach { item ->
                Row(modifier = Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                    Text(text = "•  ", color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
                    Text(text = item, fontSize = 14.sp, color = Color(0xFF424242), lineHeight = 20.sp)
                }
            }
        }
    }
}
