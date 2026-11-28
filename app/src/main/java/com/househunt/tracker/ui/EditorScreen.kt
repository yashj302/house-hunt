package com.househunt.tracker.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.househunt.tracker.data.DEFAULT_CURRENCY
import com.househunt.tracker.data.DeviceLocation
import com.househunt.tracker.data.Listing
import com.househunt.tracker.data.ListingLogic
import com.househunt.tracker.data.LocationResult
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    initial: Listing?,
    viewModel: HouseHuntViewModel,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val listingId = remember { initial?.id ?: UUID.randomUUID().toString() }
    val createdAt = remember { initial?.createdAt ?: System.currentTimeMillis() }
    val originalPhoto1 = initial?.photo1
    val originalPhoto2 = initial?.photo2

    var buildingName by remember { mutableStateOf(initial?.buildingName ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var rentText by remember {
        mutableStateOf(
            initial?.monthlyRent?.let { amount ->
                val cents = (amount * 100.0).roundToInt()
                if (cents % 100 == 0) (cents / 100).toString()
                else String.format(Locale.US, "%.2f", cents / 100.0)
            } ?: "",
        )
    }
    var currency by remember { mutableStateOf(initial?.currency ?: DEFAULT_CURRENCY) }
    var contact by remember { mutableStateOf(initial?.contact ?: "") }
    var photo1 by remember { mutableStateOf(initial?.photo1) }
    var photo2 by remember { mutableStateOf(initial?.photo2) }
    var latitude by remember { mutableStateOf(initial?.latitude) }
    var longitude by remember { mutableStateOf(initial?.longitude) }
    var shortlisted by remember { mutableStateOf(initial?.shortlisted ?: false) }
    var contacted by remember { mutableStateOf(initial?.contacted ?: false) }
    var visited by remember { mutableStateOf(initial?.visited ?: false) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var showCoordinates by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pendingSlot by remember { mutableIntStateOf(1) }
    var importingSlot by remember { mutableStateOf<Int?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var warmedFix by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var acceptWarmFix by remember { mutableStateOf(false) }
    var pendingLocationAction by remember { mutableStateOf(LocationAfterPermission.PIN) }

    fun isSession(name: String?) = name != null && name != originalPhoto1 && name != originalPhoto2

    fun setSlot(slot: Int, name: String?) {
        val previous = if (slot == 1) photo1 else photo2
        if (isSession(previous) && previous != name) viewModel.discardPhoto(previous)
        if (slot == 1) photo1 = name else photo2 = name
    }

    fun abandon() {
        if (isSession(photo1)) viewModel.discardPhoto(photo1)
        if (isSession(photo2) && photo2 != photo1) viewModel.discardPhoto(photo2)
        viewModel.pop()
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val slot = pendingSlot
        importingSlot = slot
        viewModel.importPhoto(uri) { result ->
            importingSlot = null
            result.onSuccess { setSlot(slot, it) }
                .onFailure { onMessage(it.message ?: "Could not save that photo") }
        }
    }
    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    fun warmLocation() {
        if (!hasLocationPermission()) return
        acceptWarmFix = true
        DeviceLocation.fetch(context) { result ->
            if (acceptWarmFix && result is LocationResult.Found) {
                warmedFix = result.latitude to result.longitude
            }
        }
    }

    fun saveCameraPhoto(file: File, slot: Int, fix: Pair<Double, Double>?) {
        importingSlot = slot
        viewModel.importPhoto(file, fix?.first, fix?.second) { result ->
            importingSlot = null
            file.delete()
            result.onSuccess { name ->
                setSlot(slot, name)
                if (fix != null) {
                    latitude = fix.first
                    longitude = fix.second
                    error = null
                    onMessage("Photo saved, and the pin was set from GPS.")
                }
            }.onFailure { onMessage(it.message ?: "Could not save that photo") }
        }
    }

    val camera = rememberLauncherForActivityResult(CapturePhoto()) { success ->
        val file = cameraFile
        if (!success || file == null) {
            acceptWarmFix = false
            file?.delete()
            return@rememberLauncherForActivityResult
        }
        val slot = pendingSlot
        val ready = warmedFix
        acceptWarmFix = false
        warmedFix = null
        if (ready != null) {
            saveCameraPhoto(file, slot, ready)
            return@rememberLauncherForActivityResult
        }
        if (!hasLocationPermission()) {
            saveCameraPhoto(file, slot, null)
            onMessage("Photo saved without a pin. Location permission is off.")
            return@rememberLauncherForActivityResult
        }
        locating = true
        DeviceLocation.fetch(context) { result ->
            locating = false
            when (result) {
                is LocationResult.Found -> saveCameraPhoto(file, slot, result.latitude to result.longitude)
                is LocationResult.Failed -> {
                    saveCameraPhoto(file, slot, null)
                    onMessage("Photo saved. ${result.message}")
                }
            }
        }
    }

    fun launchGallery(slot: Int) {
        pendingSlot = slot
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun openCameraCapture() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "${UUID.randomUUID()}.jpg")
        if (!file.createNewFile() && !file.exists()) {
            onMessage("Could not prepare a file for the camera.")
            return
        }
        cameraFile = file
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        try {
            camera.launch(uri)
        } catch (_: ActivityNotFoundException) {
            file.delete()
            onMessage("No camera app is available on this phone.")
        } catch (_: SecurityException) {
            file.delete()
            onMessage("Allow the camera permission, then try the photo again.")
        }
    }

    fun applyLocation() {
        locating = true
        DeviceLocation.fetch(context) { result ->
            locating = false
            when (result) {
                is LocationResult.Found -> {
                    latitude = result.latitude
                    longitude = result.longitude
                    error = null
                }
                is LocationResult.Failed -> onMessage(result.message)
            }
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            context.mainExecutor.execute { openCameraCapture() }
        } else {
            onMessage("Camera permission is off, so a photo can't be taken.")
        }
    }

    fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun ensureCameraPermissionThenOpen() {
        if (hasCameraPermission()) openCameraCapture()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        val allowed = granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        when (pendingLocationAction) {
            LocationAfterPermission.PIN ->
                if (allowed) applyLocation()
                else onMessage("Location permission is off. Enter latitude and longitude instead.")
            LocationAfterPermission.CAMERA -> {
                if (allowed) warmLocation()
                else onMessage("Taking the photo without a pin. You can enter latitude and longitude later.")
                // Launching the camera from this callback directly makes it close at once.
                context.mainExecutor.execute { ensureCameraPermissionThenOpen() }
            }
        }
    }

    fun useCurrentLocation() {
        if (hasLocationPermission()) {
            applyLocation()
        } else {
            pendingLocationAction = LocationAfterPermission.PIN
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    fun launchCamera(slot: Int) {
        pendingSlot = slot
        if (hasLocationPermission()) {
            warmLocation()
            ensureCameraPermissionThenOpen()
        } else {
            pendingLocationAction = LocationAfterPermission.CAMERA
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        }
    }

    fun save() {
        val name = buildingName.trim()
        if (name.isEmpty()) {
            error = "Add a building name."
            return
        }
        val rent = rentText.trim().replace(",", "").toDoubleOrNull()
        if (rent == null || rent < 0) {
            error = "Enter a monthly rent, using numbers only."
            return
        }
        val code = currency.trim().uppercase().ifBlank { DEFAULT_CURRENCY }
        if (code.length > 8 || code.any { it.isWhitespace() }) {
            error = "Use a short currency code such as AED."
            return
        }
        if ((latitude == null) != (longitude == null)) {
            error = "Enter both latitude and longitude."
            return
        }
        saving = true
        viewModel.save(
            Listing(
                id = listingId,
                buildingName = name,
                description = description.trim(),
                monthlyRent = rent,
                currency = code,
                contact = contact.trim(),
                photo1 = photo1,
                photo2 = photo2,
                latitude = latitude,
                longitude = longitude,
                shortlisted = shortlisted,
                contacted = contacted,
                visited = visited,
                notes = notes.trim(),
                createdAt = createdAt,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    BackHandler(enabled = !saving) { abandon() }

    if (showCoordinates) {
        CoordinateDialog(
            initialLat = latitude,
            initialLng = longitude,
            onDismiss = { showCoordinates = false },
            onSave = { lat, lng ->
                latitude = lat
                longitude = lng
                showCoordinates = false
                error = null
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial == null) "Add place" else "Edit place") },
                navigationIcon = {
                    IconButton(onClick = { if (!saving) abandon() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { save() }, enabled = !saving && importingSlot == null) {
                        Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = buildingName,
                onValueChange = { buildingName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Building name") },
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                label = { Text("Description") },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rentText,
                    onValueChange = { rentText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Monthly rent") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it },
                    modifier = Modifier.weight(0.45f),
                    singleLine = true,
                    label = { Text("Currency") },
                )
            }
            OutlinedTextField(
                value = contact,
                onValueChange = { contact = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Phone or email") },
            )
            Text("Photos", style = MaterialTheme.typography.titleMedium)
            Text(
                "Camera also takes a GPS pin, the same way a GPS camera does. Remove still deletes just the photo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoSlot(
                    title = "Photo 1",
                    file = viewModel.photoFile(photo1),
                    busy = importingSlot == 1,
                    modifier = Modifier.weight(1f),
                    onGallery = { launchGallery(1) },
                    onCamera = { launchCamera(1) },
                    onRemove = { setSlot(1, null) },
                )
                PhotoSlot(
                    title = "Photo 2",
                    file = viewModel.photoFile(photo2),
                    busy = importingSlot == 2,
                    modifier = Modifier.weight(1f),
                    onGallery = { launchGallery(2) },
                    onCamera = { launchCamera(2) },
                    onRemove = { setSlot(2, null) },
                )
            }
            Text("Status", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = shortlisted, onClick = { shortlisted = !shortlisted }, label = { Text("Shortlisted") })
                FilterChip(selected = contacted, onClick = { contacted = !contacted }, label = { Text("Contacted") })
                FilterChip(selected = visited, onClick = { visited = !visited }, label = { Text("Visited") })
            }
            LocationEditor(
                latitude = latitude,
                longitude = longitude,
                label = buildingName.ifBlank { "Listing" },
                locating = locating,
                onGps = { useCurrentLocation() },
                onManual = { showCoordinates = true },
                onClear = {
                    latitude = null
                    longitude = null
                },
                onMessage = onMessage,
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                label = { Text("Notes") },
            )
            if (error != null) {
                Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun PhotoSlot(
    title: String,
    file: File?,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onGallery: () -> Unit,
    onCamera: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        PhotoImage(
            file = file,
            contentDescription = title,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(12.dp)),
            maxPx = 600,
        )
        if (busy) {
            Text("Saving photo…", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onGallery, enabled = !busy) { Text("Gallery") }
        TextButton(onClick = onCamera, enabled = !busy) { Text("Camera") }
        if (file != null) {
            TextButton(onClick = onRemove, enabled = !busy) { Text("Remove") }
        }
    }
}

@Composable
private fun LocationEditor(
    latitude: Double?,
    longitude: Double?,
    label: String,
    locating: Boolean,
    onGps: () -> Unit,
    onManual: () -> Unit,
    onClear: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Location pin", style = MaterialTheme.typography.titleMedium)
            Text(
                "A camera photo fills this in from GPS. You can also use the phone’s location, or type latitude and longitude when GPS is unavailable.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (latitude != null && longitude != null) {
                Text("${ListingLogic.formatCoordinate(latitude)}, ${ListingLogic.formatCoordinate(longitude)}")
                Text(
                    ListingLogic.mapLink(latitude, longitude),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row {
                    TextButton(onClick = {
                        if (!openMap(context, latitude, longitude, label)) {
                            onMessage("No maps app found. Copy the map link instead.")
                        }
                    }) {
                        Icon(Icons.Filled.Map, contentDescription = null)
                        Text(" Open map")
                    }
                    TextButton(onClick = { copyMapLink(context, latitude, longitude) }) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Text(" Copy link")
                    }
                }
            } else {
                Text("No pin yet")
            }
            TextButton(onClick = onGps, enabled = !locating) {
                Icon(Icons.Filled.MyLocation, contentDescription = null)
                Text(if (locating) " Getting location…" else " Use current location")
            }
            TextButton(onClick = onManual) { Text("Enter latitude and longitude") }
            if (latitude != null) {
                TextButton(onClick = onClear) { Text("Clear pin") }
            }
        }
    }
}

@Composable
private fun CoordinateDialog(
    initialLat: Double?,
    initialLng: Double?,
    onDismiss: () -> Unit,
    onSave: (Double, Double) -> Unit,
) {
    var latText by remember {
        mutableStateOf(initialLat?.let(ListingLogic::formatCoordinate) ?: "")
    }
    var lngText by remember {
        mutableStateOf(initialLng?.let(ListingLogic::formatCoordinate) ?: "")
    }
    var paste by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Latitude and longitude") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("South and west are negative. Dubai is about 25.2048 and 55.2708.")
                OutlinedTextField(
                    value = latText,
                    onValueChange = { latText = it },
                    label = { Text("Latitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                )
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { lngText = it },
                    label = { Text("Longitude") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                )
                OutlinedTextField(
                    value = paste,
                    onValueChange = { paste = it },
                    label = { Text("Or paste a pair") },
                    placeholder = { Text("25.2048, 55.2708") },
                    singleLine = true,
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val pasted = ListingLogic.parseCoordinatePair(paste)
                val lat = pasted?.first ?: latText.trim().toDoubleOrNull()
                val lng = pasted?.second ?: lngText.trim().toDoubleOrNull()
                if (lat == null || lng == null) {
                    error = "Enter both numbers."
                    return@TextButton
                }
                if (!ListingLogic.validLatitude(lat) || !ListingLogic.validLongitude(lng)) {
                    error = "Latitude must be between -90 and 90, and longitude between -180 and 180."
                    return@TextButton
                }
                onSave(lat, lng)
            }) { Text("Save pin") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private enum class LocationAfterPermission {
    PIN,
    CAMERA,
}
