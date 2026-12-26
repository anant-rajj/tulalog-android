package com.hisaabkitaab.ledger.ui

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.hisaabkitaab.ledger.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.hisaabkitaab.ledger.data.CallRecordingEntity
import com.hisaabkitaab.ledger.data.CustomerEntity
import com.hisaabkitaab.ledger.data.TransactionEntity
import com.hisaabkitaab.ledger.ui.theme.*
import com.hisaabkitaab.ledger.update.AppUpdatePolicy
import com.hisaabkitaab.ledger.update.InAppUpdater
import com.hisaabkitaab.ledger.util.CalcState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.hisaabkitaab.ledger.util.CollectionReminderScheduler
import com.hisaabkitaab.ledger.util.CustomerPhotoHelper
import com.hisaabkitaab.ledger.util.Formatters
import com.hisaabkitaab.ledger.util.IntentHelpers
import com.hisaabkitaab.ledger.util.LocalLocationHelper
import com.hisaabkitaab.ledger.util.ProfilePrefs
import com.hisaabkitaab.ledger.util.ProfileSettings
import com.hisaabkitaab.ledger.util.ReminderNotifier
import com.hisaabkitaab.ledger.util.SafeCalculator
import kotlin.math.roundToLong

@Composable
fun HisaabKitaabNavHost(vm: HisaabKitaabViewModel) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm = vm,
                onOpenCustomer = { id -> navController.navigate("ledger/$id") },
                onOpenProfile = { navController.navigate("profile") },
                onAddCustomer = { name, phone ->
                    val encName = Uri.encode(name)
                    val encPhone = Uri.encode(phone)
                    navController.navigate("customer_form?name=$encName&phone=$encPhone")
                }
            )
        }
        composable("profile") {
            ProfileScreen(
                vm = vm,
                onBack = { navController.popBackStack() }
            )
        }
        composable("customer_form?name={name}&phone={phone}") { entry ->
            val name = entry.arguments?.getString("name").orEmpty()
            val phone = entry.arguments?.getString("phone").orEmpty()
            AddCustomerScreen(
                initialName = name,
                initialPhone = phone,
                vm = vm,
                onBack = { navController.popBackStack() },
                onSaved = { newId ->
                    navController.popBackStack()
                    navController.navigate("ledger/$newId")
                }
            )
        }
        composable("ledger/{customerId}") { entry ->
            val id = entry.arguments?.getString("customerId").orEmpty()
            LedgerScreen(
                customerId = id,
                vm = vm,
                onBack = { navController.popBackStack() },
                onNewTx = { type -> navController.navigate("entry/$id/$type") },
                onOpenRecordings = { navController.navigate("recordings/$id") }
            )
        }
        composable("entry/{customerId}/{type}") { entry ->
            val id = entry.arguments?.getString("customerId").orEmpty()
            val type = entry.arguments?.getString("type") ?: "GAVE"
            TransactionEntryScreen(
                customerId = id,
                type = type,
                vm = vm,
                onBack = { navController.popBackStack() }
            )
        }
        composable("recordings/{customerId}") { entry ->
            val id = entry.arguments?.getString("customerId").orEmpty()
            CallRecordingsScreen(
                customerId = id,
                vm = vm,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: HisaabKitaabViewModel,
    onOpenCustomer: (String) -> Unit,
    onOpenProfile: () -> Unit,
    onAddCustomer: (String, String) -> Unit
) {
    val state by vm.homeState.collectAsState()
    val profile by vm.profile.collectAsState()
    var query by remember { mutableStateOf("") }
    var menuCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var deleteConfirmCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var photoTargetCustomerId by remember { mutableStateOf<String?>(null) }
    var photoVersion by remember { mutableIntStateOf(0) }
    var channelDialogTarget by remember { mutableStateOf<Pair<CustomerEntity, String>?>(null) }
    var prefVersion by remember { mutableIntStateOf(0) }
    val homeScope = rememberCoroutineScope()
    val ctx = LocalContext.current

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = photoTargetCustomerId ?: return@rememberLauncherForActivityResult
        photoTargetCustomerId = null
        if (uri != null) {
            homeScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    CustomerPhotoHelper.savePhotoFromUri(ctx, targetId, uri)
                }
                if (ok) {
                    photoVersion++
                    Toast.makeText(ctx, "Photo updated", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(ctx, "Could not save selected photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Zero-permission Android Contact Picker (ACTION_PICK)
    val contactPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.query(
            uri,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val n = cursor.getString(0).orEmpty()
                val p = cursor.getString(1).orEmpty().filter { it.isDigit() }.takeLast(10)
                onAddCustomer(n, p)
            }
        }
    }

    val filtered = state.customers.filter {
        query.isBlank() || it.customer.name.contains(query, ignoreCase = true) ||
            it.customer.phone.contains(query)
    }

    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAddCustomer("", "") },
                containerColor = TulaPrimary,
                contentColor = Color.White,
                icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                text = { Text("ADD CUSTOMER", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TulaBg)
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TulaPrimary)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var currentLocationText by remember { mutableStateOf("Finding location...") }
                    val locScope = rememberCoroutineScope()
                    val locPermLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) { results ->
                        val granted = results[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                            results[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
                        if (granted) {
                            currentLocationText = "Finding location..."
                            locScope.launch {
                                currentLocationText = LocalLocationHelper.getCityState(ctx) ?: "Tap to refresh location"
                            }
                        } else {
                            currentLocationText = "Tap to allow location"
                        }
                    }
                    LaunchedEffect(Unit) {
                        if (LocalLocationHelper.hasLocationPermission(ctx)) {
                            currentLocationText = LocalLocationHelper.getCityState(ctx) ?: "Tap to refresh location"
                        } else {
                            locPermLauncher.launch(
                                arrayOf(
                                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.hisaab_kitaab_logo),
                            contentDescription = "Open Profile & Messages",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable { onOpenProfile() }
                        )
                        Column {
                            Text(
                                "Hisaab Kitaab",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onOpenProfile() }
                            )
                            Text(
                                currentLocationText,
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable {
                                    if (LocalLocationHelper.hasLocationPermission(ctx)) {
                                        currentLocationText = "Finding location..."
                                        locScope.launch {
                                            currentLocationText = LocalLocationHelper.getCityState(ctx) ?: "Tap to refresh location"
                                        }
                                    } else {
                                        locPermLauncher.launch(
                                            arrayOf(
                                                android.Manifest.permission.ACCESS_FINE_LOCATION,
                                                android.Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    }
                                }
                            )
                        }
                    }
                    val scope = rememberCoroutineScope()
                    var updateStatus by remember { mutableStateOf<AppUpdatePolicy.UpdateStatus?>(null) }
                    var downloadingUpdate by remember { mutableStateOf(false) }
                    var downloadProgress by remember { mutableIntStateOf(0) }
                    var downloadStatusText by remember { mutableStateOf("") }
                    val notifPermLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { /* permission handled cleanly on Android 13+ */ }
                    val lifecycleOwner = LocalLifecycleOwner.current
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME && !downloadingUpdate) {
                                scope.launch {
                                    val res = AppUpdatePolicy.checkGitHubRelease(ctx)
                                    if (res.updateAvailable) {
                                        updateStatus = res
                                        res.latestVersion?.let { ReminderNotifier.showUpdateAlert(ctx, it) }
                                    }
                                }
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    LaunchedEffect(Unit) {
                        ReminderNotifier.ensureChannels(ctx)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                            !ReminderNotifier.hasNotificationPermission(ctx)
                        ) {
                            notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable {
                            scope.launch {
                                val res = AppUpdatePolicy.checkGitHubRelease(ctx)
                                if (res.updateAvailable) {
                                    updateStatus = res
                                } else if (res.error != null) {
                                    Toast.makeText(ctx, "Update check failed: ${res.error}", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(ctx, "Up to date (v${res.currentVersion})", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Text(
                            if (updateStatus != null) "Update ${updateStatus?.latestVersion}" else "Hisaab Kitaab",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    updateStatus?.let { upd ->
                        AlertDialog(
                            onDismissRequest = { if (!downloadingUpdate) updateStatus = null },
                            title = { Text("Update Available (${upd.latestVersion})") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        if (downloadingUpdate)
                                            (if (downloadStatusText.isNotBlank()) "$downloadStatusText ($downloadProgress%)" else "Downloading update: $downloadProgress%")
                                        else
                                            "You are on v${upd.currentVersion}. Tap Update Now to download and install directly inside the app — all local data stays safe."
                                    )
                                    if (downloadingUpdate) {
                                        LinearProgressIndicator(
                                            progress = { downloadProgress / 100f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    enabled = !downloadingUpdate,
                                    onClick = {
                                        downloadingUpdate = true
                                        downloadProgress = 0
                                        downloadStatusText = "Downloading update"
                                        scope.launch {
                                            InAppUpdater.downloadAndInstall(
                                                context = ctx,
                                                apkUrl = upd.downloadUrl,
                                                versionTag = upd.latestVersion ?: "latest",
                                                onProgress = { pct -> downloadProgress = pct },
                                                onStatus = { st -> downloadStatusText = st },
                                                onError = { msg ->
                                                    downloadingUpdate = false
                                                    downloadStatusText = ""
                                                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                                }
                                            )
                                            downloadingUpdate = false
                                            downloadStatusText = ""
                                            updateStatus = null
                                        }
                                    }
                                ) {
                                    Text(
                                        if (downloadingUpdate) "Downloading..." else "Update Now",
                                        color = TulaPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            dismissButton = {
                                if (!downloadingUpdate) {
                                    TextButton(onClick = { updateStatus = null }) {
                                        Text("Later")
                                    }
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("You will give", color = TulaMuted, fontSize = 12.sp)
                            Text(
                                Formatters.formatInr(state.totalYouWillGivePaise),
                                color = TulaGotGreen,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Box(Modifier.width(1.dp).height(34.dp).background(TulaBorder))
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("You will get", color = TulaMuted, fontSize = 12.sp)
                            Text(
                                Formatters.formatInr(state.totalYouWillGetPaise),
                                color = TulaGaveRed,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search Customer") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                        contactPicker.launch(intent)
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                ) {
                    Icon(Icons.Default.Contacts, contentDescription = "Pick from Contacts", tint = TulaPrimary)
                }
            }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.customer.id }) { row ->
                    val balColor = when {
                        row.balancePaise > 0 -> TulaGaveRed
                        row.balancePaise < 0 -> TulaGotGreen
                        else -> TulaMuted
                    }
                    val avatarBitmap = remember(row.customer.id, photoVersion) {
                        CustomerPhotoHelper.loadBitmap(ctx, row.customer.id)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .combinedClickable(
                                onClick = { onOpenCustomer(row.customer.id) },
                                onLongClick = { menuCustomer = row.customer }
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(TulaPrimaryLight),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarBitmap != null) {
                                Image(
                                    bitmap = avatarBitmap.asImageBitmap(),
                                    contentDescription = "${row.customer.name} photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    row.customer.name.firstOrNull()?.uppercase() ?: "?",
                                    color = TulaPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(row.customer.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Formatters.displayPhone(row.customer.phone), color = TulaMuted, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.formatInr(row.balancePaise), color = balColor, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            if (row.balancePaise > 0) {
                                Text("REMIND ›", color = TulaPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFFEEF2F6))
                }
            }
        }
    }

    menuCustomer?.let { target ->
        val hasPhoto = remember(target.id, photoVersion) {
            CustomerPhotoHelper.getPhotoFile(ctx, target.id) != null
        }
        AlertDialog(
            onDismissRequest = { menuCustomer = null },
            title = {
                Column {
                    Text(target.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(Formatters.displayPhone(target.phone), color = TulaMuted, fontSize = 13.sp)
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                photoTargetCustomerId = target.id
                                menuCustomer = null
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = TulaPrimary)
                        Text("Change Photo / Logo", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    if (hasPhoto) {
                        HorizontalDivider(color = Color(0xFFEEF2F6))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    CustomerPhotoHelper.deletePhoto(ctx, target.id)
                                    photoVersion++
                                    menuCustomer = null
                                    Toast.makeText(ctx, "Photo removed", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.HideImage, contentDescription = null, tint = TulaMuted)
                            Text("Remove Photo", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    HorizontalDivider(color = Color(0xFFEEF2F6))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val bal = state.customers.firstOrNull { it.customer.id == target.id }?.balancePaise ?: 0L
                                val msg = ProfilePrefs.formatMessage(
                                    template = profile.reminderTemplate,
                                    customerName = target.name,
                                    amountPaise = 0L,
                                    balancePaise = bal,
                                    settings = profile
                                )
                                val savedChannel = ProfilePrefs.getCustomerChannel(ctx, target.id)
                                menuCustomer = null
                                when (savedChannel) {
                                    ProfileSettings.CHANNEL_WHATSAPP -> IntentHelpers.openWhatsAppReminder(ctx, target.phone, msg)
                                    ProfileSettings.CHANNEL_SMS -> IntentHelpers.openSmsComposer(ctx, target.phone, msg)
                                    else -> channelDialogTarget = target to msg
                                }
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Chat, contentDescription = null, tint = TulaPrimary)
                        Text("Send Reminder", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = Color(0xFFEEF2F6))
                    val savedPref = remember(target.id, prefVersion) {
                        ProfilePrefs.getCustomerChannel(ctx, target.id)
                    }
                    val prefLabel = when (savedPref) {
                        ProfileSettings.CHANNEL_WHATSAPP -> "Always WhatsApp"
                        ProfileSettings.CHANNEL_SMS -> "Always SMS"
                        else -> "Ask every time"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val next = when (savedPref) {
                                    ProfilePrefs.CUSTOMER_CHANNEL_ASK -> ProfileSettings.CHANNEL_WHATSAPP
                                    ProfileSettings.CHANNEL_WHATSAPP -> ProfileSettings.CHANNEL_SMS
                                    else -> ProfilePrefs.CUSTOMER_CHANNEL_ASK
                                }
                                ProfilePrefs.setCustomerChannel(ctx, target.id, next)
                                prefVersion++
                                val nextLabel = when (next) {
                                    ProfileSettings.CHANNEL_WHATSAPP -> "Always WhatsApp"
                                    ProfileSettings.CHANNEL_SMS -> "Always SMS"
                                    else -> "Ask every time"
                                }
                                Toast.makeText(ctx, "${target.name}: $nextLabel", Toast.LENGTH_SHORT).show()
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Sms, contentDescription = null, tint = TulaPrimary)
                        Column {
                            Text("Message App (this person)", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(prefLabel, fontSize = 12.sp, color = TulaMuted)
                        }
                    }
                    HorizontalDivider(color = Color(0xFFEEF2F6))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                menuCustomer = null
                                deleteConfirmCustomer = target
                            }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = null, tint = TulaGaveRed)
                        Text("Delete Customer", color = TulaGaveRed, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuCustomer = null }) {
                    Text("Close")
                }
            }
        )
    }

    deleteConfirmCustomer?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmCustomer = null },
            title = { Text("Delete ${target.name}?") },
            text = {
                Text("This will permanently delete this customer, all their transactions, any scheduled reminder, and their saved photo from this device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteCustomer(target)
                        photoVersion++
                        deleteConfirmCustomer = null
                        Toast.makeText(ctx, "Deleted ${target.name}", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Delete", color = TulaGaveRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmCustomer = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    channelDialogTarget?.let { (target, msg) ->
        SendChannelDialog(
            customerName = target.name,
            onDismiss = { channelDialogTarget = null },
            onSelect = { chosen, rememberForCustomer ->
                if (rememberForCustomer) {
                    ProfilePrefs.setCustomerChannel(ctx, target.id, chosen)
                    prefVersion++
                }
                channelDialogTarget = null
                when (chosen) {
                    ProfileSettings.CHANNEL_WHATSAPP -> IntentHelpers.openWhatsAppReminder(ctx, target.phone, msg)
                    ProfileSettings.CHANNEL_SMS -> IntentHelpers.openSmsComposer(ctx, target.phone, msg)
                }
            }
        )
    }
}

@Composable
private fun SendChannelDialog(
    customerName: String,
    onDismiss: () -> Unit,
    onSelect: (channel: String, rememberForCustomer: Boolean) -> Unit
) {
    var rememberChoice by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Send message via...") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose how to message $customerName:", fontSize = 13.sp, color = TulaMuted)
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { rememberChoice = !rememberChoice },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                    Text("Always use this for $customerName", fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSelect(ProfileSettings.CHANNEL_WHATSAPP, rememberChoice) },
                        colors = ButtonDefaults.buttonColors(containerColor = TulaGotGreen),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("WhatsApp", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Button(
                        onClick = { onSelect(ProfileSettings.CHANNEL_SMS, rememberChoice) },
                        colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("SMS", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Skip")
            }
        }
    )
}

@Composable
fun AddCustomerScreen(
    initialName: String,
    initialPhone: String,
    vm: HisaabKitaabViewModel,
    onBack: () -> Unit,
    onSaved: (String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var phone by remember { mutableStateOf(initialPhone) }
    var address by remember { mutableStateOf("") }
    var extraInfo by remember { mutableStateOf("") }
    var showExtra by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    // Zero-permission Android Contact Picker (ACTION_PICK) inside Add Customer
    val pickContactLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.query(
            uri,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0) ?: ""
                val p = (c.getString(1) ?: "").filter { it.isDigit() }.takeLast(10)
                if (n.isNotBlank()) name = n
                if (p.isNotBlank()) phone = p
            }
        }
    }

    Column(Modifier.fillMaxSize().background(TulaBg)) {
        Row(
            Modifier.fillMaxWidth().background(TulaPrimary).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text("Add Customer", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Column(
            Modifier.weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
                    try {
                        pickContactLauncher.launch(intent)
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(ctx, "No Contacts app available", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Default.Contacts, contentDescription = "Pick from Contacts", tint = TulaPrimary)
                Spacer(Modifier.width(8.dp))
                Text("PICK FROM CONTACTS", color = TulaPrimary, fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Customer Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(10) },
                label = { Text("Mobile Number (+91)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(onClick = { showExtra = !showExtra }) {
                Text(
                    if (showExtra) "HIDE ADDRESS & EXTRA INFO" else "+ ADD ADDRESS & EXTRA INFO (OPTIONAL)",
                    color = TulaPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
            if (showExtra) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = extraInfo,
                    onValueChange = { extraInfo = it },
                    label = { Text("Extra Information / Notes") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Button(
            onClick = {
                if (name.isBlank() || phone.length < 10) {
                    Toast.makeText(ctx, "Enter name & 10-digit phone number", Toast.LENGTH_SHORT).show()
                } else {
                    vm.saveCustomer(null, name, phone, address, extraInfo, onSaved)
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(14.dp).height(50.dp)
        ) {
            Text("ADD CUSTOMER", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun LedgerScreen(
    customerId: String,
    vm: HisaabKitaabViewModel,
    onBack: () -> Unit,
    onNewTx: (String) -> Unit,
    onOpenRecordings: () -> Unit
) {
    val customer by vm.observeCustomer(customerId).collectAsState(initial = null)
    val txs by vm.observeTransactions(customerId).collectAsState(initial = emptyList())
    val recs by vm.observeRecordings(customerId).collectAsState(initial = emptyList())
    val ctx = LocalContext.current

    val c = customer ?: return
    var running = 0L
    val withRunning = txs.map { tx ->
        running += if (tx.type == "GAVE") tx.amountPaise else -tx.amountPaise
        tx to running
    }
    val netBalance = running

    Column(Modifier.fillMaxSize().background(TulaBg)) {
        // Header with phone number directly beneath customer name
        Row(
            Modifier.fillMaxWidth().background(TulaPrimary).padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(c.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Formatters.displayPhone(c.phone), color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
            }
            IconButton(onClick = { IntentHelpers.openDialer(ctx, c.phone) }) {
                Icon(Icons.Default.Call, contentDescription = "Call Customer", tint = Color.White)
            }
        }

        // Balance Card
        Box(Modifier.fillMaxWidth().background(TulaPrimary).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            when {
                                netBalance > 0 -> "You will get"
                                netBalance < 0 -> "You will give"
                                else -> "Settled up"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        Text(
                            Formatters.formatInr(netBalance),
                            color = if (netBalance > 0) TulaGaveRed else if (netBalance < 0) TulaGotGreen else TulaMuted,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                    }
                    HorizontalDivider(color = TulaBorder)
                    val dateFmt = remember { java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.ENGLISH) }
                    val timeFmt = remember { java.text.SimpleDateFormat("hh:mm a", java.util.Locale.ENGLISH) }
                    val isoFmt = remember { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US) }
                    val ledgerProfile by vm.profile.collectAsState()
                    var pendingColCal by remember { mutableStateOf<java.util.Calendar?>(null) }
                    var pendingHour by remember { mutableIntStateOf(9) }
                    var pendingMinute by remember { mutableIntStateOf(0) }
                    var pendingCustomerMsg by remember { mutableStateOf<String?>(null) }
                    val displayColDate = remember(c.reminderDateIso) {
                        val iso = c.reminderDateIso
                        if (iso.isNullOrBlank()) null
                        else runCatching { isoFmt.parse(iso)?.let { dateFmt.format(it) } }.getOrNull() ?: iso
                    }
                    fun formatPickedTime(h: Int, m: Int): String {
                        val tCal = java.util.Calendar.getInstance().apply {
                            set(java.util.Calendar.HOUR_OF_DAY, h)
                            set(java.util.Calendar.MINUTE, m)
                        }
                        return timeFmt.format(tCal.time)
                    }
                    fun scheduleForMe(cal: java.util.Calendar, h: Int, m: Int) {
                        val iso = isoFmt.format(cal.time)
                        val label = dateFmt.format(cal.time)
                        val tLabel = formatPickedTime(h, m)
                        vm.setCollectionDate(c, iso)
                        CollectionReminderScheduler.schedule(
                            context = ctx,
                            customerId = c.id,
                            customerName = c.name,
                            amountFormatted = Formatters.formatInr(netBalance),
                            dateCal = cal,
                            hourOfDay = h,
                            minute = m
                        )
                        ReminderNotifier.showReminder(
                            ctx,
                            c.id.hashCode(),
                            "Collection date set: ${c.name}",
                            "Reminder scheduled for $label at $tLabel (${Formatters.formatInr(netBalance)})"
                        )
                        Toast.makeText(ctx, "Reminder set for $label at $tLabel", Toast.LENGTH_SHORT).show()
                    }
                    fun sendToCustomerForDate(cal: java.util.Calendar, h: Int, m: Int) {
                        val label = dateFmt.format(cal.time)
                        val tLabel = formatPickedTime(h, m)
                        val baseMsg = ProfilePrefs.formatMessage(
                            template = ledgerProfile.reminderTemplate,
                            customerName = c.name,
                            amountPaise = 0L,
                            balancePaise = netBalance,
                            settings = ledgerProfile
                        )
                        val msg = "$baseMsg (Due date: $label, $tLabel)"
                        when (ProfilePrefs.getCustomerChannel(ctx, c.id)) {
                            ProfileSettings.CHANNEL_WHATSAPP -> IntentHelpers.openWhatsAppReminder(ctx, c.phone, msg)
                            ProfileSettings.CHANNEL_SMS -> IntentHelpers.openSmsComposer(ctx, c.phone, msg)
                            else -> pendingCustomerMsg = msg
                        }
                    }
                    fun pickCollectionDate(cal: java.util.Calendar) {
                        pendingColCal = cal
                    }
                    fun openCalendarPicker() {
                        val cal = java.util.Calendar.getInstance()
                        c.reminderDateIso?.let { iso ->
                            runCatching { isoFmt.parse(iso)?.let { cal.time = it } }
                        }
                        android.app.DatePickerDialog(
                            ctx,
                            { _, y, m, d ->
                                val picked = java.util.Calendar.getInstance().apply { set(y, m, d) }
                                pickCollectionDate(picked)
                            },
                            cal.get(java.util.Calendar.YEAR),
                            cal.get(java.util.Calendar.MONTH),
                            cal.get(java.util.Calendar.DAY_OF_MONTH)
                        ).show()
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { openCalendarPicker() },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CalendarMonth, contentDescription = "Collection Date", tint = TulaPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (displayColDate != null) "Collection date: $displayColDate" else "Set collection date",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (displayColDate != null) TulaPrimary else TulaMuted
                            )
                        }
                        if (displayColDate != null) {
                            Text(
                                "Clear",
                                fontSize = 11.sp,
                                color = TulaGaveRed,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    vm.setCollectionDate(c, null)
                                    CollectionReminderScheduler.cancel(ctx, c.id)
                                    Toast.makeText(ctx, "Collection date cleared", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, 7) }
                                pickCollectionDate(cal)
                            },
                            label = { Text("Next week", fontSize = 11.sp) }
                        )
                        AssistChip(
                            onClick = {
                                val cal = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, 1) }
                                pickCollectionDate(cal)
                            },
                            label = { Text("Next month", fontSize = 11.sp) }
                        )
                        AssistChip(
                            onClick = { openCalendarPicker() },
                            label = { Text("Calendar", fontSize = 11.sp) }
                        )
                    }
                    pendingColCal?.let { chosenCal ->
                        val dateLabel = dateFmt.format(chosenCal.time)
                        val tLabel = formatPickedTime(pendingHour, pendingMinute)
                        AlertDialog(
                            onDismissRequest = { pendingColCal = null },
                            title = { Text("Set Reminder — $dateLabel") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(TulaPrimaryLight)
                                            .clickable {
                                                android.app.TimePickerDialog(
                                                    ctx,
                                                    { _, h, m ->
                                                        pendingHour = h
                                                        pendingMinute = m
                                                    },
                                                    pendingHour,
                                                    pendingMinute,
                                                    false
                                                ).show()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Timer: $tLabel", fontWeight = FontWeight.SemiBold, color = TulaPrimary, fontSize = 14.sp)
                                        Text("Change", color = TulaPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text("Who is this reminder for?", fontSize = 13.sp, color = TulaMuted)
                                    Button(
                                        onClick = {
                                            pendingColCal = null
                                            scheduleForMe(chosenCal, pendingHour, pendingMinute)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("For Me only (phone alarm)", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            pendingColCal = null
                                            sendToCustomerForDate(chosenCal, pendingHour, pendingMinute)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("For ${c.name} only (WhatsApp/SMS)", color = TulaPrimary, fontWeight = FontWeight.Bold)
                                    }
                                    Button(
                                        onClick = {
                                            pendingColCal = null
                                            scheduleForMe(chosenCal, pendingHour, pendingMinute)
                                            sendToCustomerForDate(chosenCal, pendingHour, pendingMinute)
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = TulaGotGreen),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("For Both (Me + ${c.name})", fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { pendingColCal = null }) {
                                    Text("Cancel")
                                }
                            }
                        )
                    }
                    pendingCustomerMsg?.let { msg ->
                        SendChannelDialog(
                            customerName = c.name,
                            onDismiss = { pendingCustomerMsg = null },
                            onSelect = { chosen, rememberForCustomer ->
                                if (rememberForCustomer) {
                                    ProfilePrefs.setCustomerChannel(ctx, c.id, chosen)
                                }
                                pendingCustomerMsg = null
                                when (chosen) {
                                    ProfileSettings.CHANNEL_WHATSAPP -> IntentHelpers.openWhatsAppReminder(ctx, c.phone, msg)
                                    ProfileSettings.CHANNEL_SMS -> IntentHelpers.openSmsComposer(ctx, c.phone, msg)
                                }
                            }
                        )
                    }
                }
            }
        }

        // 4-item Action Strip: Report | Reminder | SMS | Recordings
        val profile by vm.profile.collectAsState()
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            ActionStripItem(Icons.Default.PictureAsPdf, "Report") {
                Toast.makeText(ctx, "Statement: ${txs.size} entries • Net ${Formatters.formatInr(netBalance)}", Toast.LENGTH_SHORT).show()
            }
            ActionStripItem(Icons.Default.Chat, "Reminder") {
                val msg = ProfilePrefs.formatMessage(
                    template = profile.reminderTemplate,
                    customerName = c.name,
                    amountPaise = 0L,
                    balancePaise = netBalance,
                    settings = profile
                )
                IntentHelpers.openWhatsAppReminder(ctx, c.phone, msg)
            }
            ActionStripItem(Icons.Default.Sms, "SMS") {
                val msg = ProfilePrefs.formatMessage(
                    template = profile.reminderTemplate,
                    customerName = c.name,
                    amountPaise = 0L,
                    balancePaise = netBalance,
                    settings = profile
                )
                IntentHelpers.openSmsComposer(ctx, c.phone, msg)
            }
            ActionStripItem(Icons.Default.Mic, if (recs.isEmpty()) "Recordings" else "Rec (${recs.size})") {
                onOpenRecordings()
            }
        }
        HorizontalDivider(color = TulaBorder)

        LazyColumn(Modifier.weight(1f).padding(vertical = 6.dp)) {
            items(withRunning.reversed(), key = { it.first.id }) { (tx, balAfter) ->
                TransactionRowCard(tx, balAfter)
            }
        }

        // Bottom Sticky Buttons
        Row(
            Modifier.fillMaxWidth().background(Color.White).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = { onNewTx("GAVE") },
                colors = ButtonDefaults.buttonColors(containerColor = TulaGaveRed),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("YOU GAVE ₹", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onNewTx("GOT") },
                colors = ButtonDefaults.buttonColors(containerColor = TulaGotGreen),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Text("YOU GOT ₹", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ActionStripItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = TulaPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TulaText)
    }
}

@Composable
private fun TransactionRowCard(tx: TransactionEntity, balAfter: Long) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Formatters.formatDateTime(tx.timestampMillis), color = TulaMuted, fontSize = 11.sp)
                Text(
                    "Bal. ${Formatters.formatInr(balAfter)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF92400E)
                )
                if (tx.note.isNotBlank()) {
                    Text(tx.note, fontSize = 13.sp, color = TulaText)
                }
            }
            Text(
                Formatters.formatInr(tx.amountPaise),
                color = if (tx.type == "GAVE") TulaGaveRed else TulaGotGreen,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
fun TransactionEntryScreen(
    customerId: String,
    type: String,
    vm: HisaabKitaabViewModel,
    onBack: () -> Unit
) {
    var calcState by remember { mutableStateOf(CalcState()) }
    var note by remember { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<String>() }
    val ctx = LocalContext.current
    val accent = if (type == "GAVE") TulaGaveRed else TulaGotGreen
    val customer by vm.observeCustomer(customerId).collectAsState(initial = null)
    val txs by vm.observeTransactions(customerId).collectAsState(initial = emptyList())
    val profile by vm.profile.collectAsState()
    var pendingSend by remember { mutableStateOf<Pair<CustomerEntity, String>?>(null) }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && attachments.size < 4) attachments.add("photo::BillPhoto::${uri}")
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && attachments.size < 4) attachments.add("pdf::Bill.pdf::${uri}")
    }

    val eval = calcState.evaluate()

    Column(Modifier.fillMaxSize().background(TulaBg)) {
        Row(
            Modifier.fillMaxWidth().background(accent).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                if (type == "GAVE") "You gave ₹${Formatters.formatInr((eval.value * 100).roundToLong())}"
                else "You got ₹${Formatters.formatInr((eval.value * 100).roundToLong())}",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        }
        Column(
            Modifier.weight(1f).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(
                        "₹ ${calcState.displayExpression}",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent
                    )
                    Text(
                        when {
                            !eval.ok -> eval.error ?: "Error"
                            eval.hasOperator -> "= ₹${eval.value}"
                            else -> "Safe calculator ready"
                        },
                        fontSize = 12.5.sp,
                        color = if (!eval.ok) TulaGaveRed else TulaMuted
                    )
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("Enter details (item, reason, bill no.)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Add Photo") }
                OutlinedButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) {
                    Text("Add PDF")
                }
            }
            if (attachments.isNotEmpty()) {
                Text("${attachments.size}/4 bills attached", fontSize = 12.sp, color = TulaPrimary)
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xFFE2E8F0)).padding(8.dp)) {
            Button(
                onClick = {
                    if (eval.ok && eval.value > 0.0) {
                        val paise = (eval.value * 100.0).roundToLong()
                        val oldBal = txs.sumOf { if (it.type == "GAVE") it.amountPaise else -it.amountPaise }
                        val newBal = oldBal + if (type == "GAVE") paise else -paise
                        vm.saveTransaction(customerId, type, paise, note, System.currentTimeMillis(), attachments.joinToString("|"))
                        Toast.makeText(ctx, "Transaction saved", Toast.LENGTH_SHORT).show()
                        val c = customer
                        if (c != null && profile.autoSendChannel != ProfileSettings.CHANNEL_OFF) {
                            val tpl = if (type == "GAVE") profile.gaveTemplate else profile.gotTemplate
                            val msg = ProfilePrefs.formatMessage(tpl, c.name, paise, newBal, profile)
                            when (ProfilePrefs.getCustomerChannel(ctx, c.id)) {
                                ProfileSettings.CHANNEL_WHATSAPP -> {
                                    IntentHelpers.openWhatsAppReminder(ctx, c.phone, msg)
                                    onBack()
                                }
                                ProfileSettings.CHANNEL_SMS -> {
                                    IntentHelpers.openSmsComposer(ctx, c.phone, msg)
                                    onBack()
                                }
                                else -> pendingSend = c to msg
                            }
                        } else {
                            onBack()
                        }
                    }
                },
                enabled = eval.ok && eval.value > 0.0,
                colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp).height(46.dp)
            ) {
                Text("SAVE", fontWeight = FontWeight.Bold)
            }
            val rows = listOf(
                listOf("C", "M+", "M-", "BACK"),
                listOf("7", "8", "9", "÷"),
                listOf("4", "5", "6", "×"),
                listOf("1", "2", "3", "-"),
                listOf("0", ".", "=", "+")
            )
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { key ->
                        val isOp = SafeCalculator.isOp(key) || key == "="
                        Button(
                            onClick = { calcState = SafeCalculator.onKey(calcState, key) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isOp) TulaPrimary else Color.White,
                                contentColor = if (isOp) Color.White else TulaText
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.weight(1f).padding(vertical = 3.dp).height(46.dp)
                        ) {
                            Text(if (key == "BACK") "⌫" else key, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        }
                    }
                }
            }
        }
    }

    pendingSend?.let { (target, msg) ->
        SendChannelDialog(
            customerName = target.name,
            onDismiss = {
                pendingSend = null
                onBack()
            },
            onSelect = { chosen, rememberForCustomer ->
                if (rememberForCustomer) {
                    ProfilePrefs.setCustomerChannel(ctx, target.id, chosen)
                }
                pendingSend = null
                when (chosen) {
                    ProfileSettings.CHANNEL_WHATSAPP -> IntentHelpers.openWhatsAppReminder(ctx, target.phone, msg)
                    ProfileSettings.CHANNEL_SMS -> IntentHelpers.openSmsComposer(ctx, target.phone, msg)
                }
                onBack()
            }
        )
    }
}

@Composable
fun ProfileScreen(
    vm: HisaabKitaabViewModel,
    onBack: () -> Unit
) {
    val current by vm.profile.collectAsState()
    var ownerName by remember(current) { mutableStateOf(current.ownerName) }
    var ownerPhone by remember(current) { mutableStateOf(current.ownerPhone) }
    var gaveTemplate by remember(current) { mutableStateOf(current.gaveTemplate) }
    var gotTemplate by remember(current) { mutableStateOf(current.gotTemplate) }
    var reminderTemplate by remember(current) { mutableStateOf(current.reminderTemplate) }
    var channel by remember(current) { mutableStateOf(current.autoSendChannel) }
    val ctx = LocalContext.current

    Column(Modifier.fillMaxSize().background(TulaBg)) {
        Row(
            Modifier.fillMaxWidth().background(TulaPrimary).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text("My Profile & Messages", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            modifier = Modifier.weight(1f).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("My Profile", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TulaPrimary)
                        OutlinedTextField(
                            value = ownerName,
                            onValueChange = { ownerName = it },
                            label = { Text("Your Name / Business Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ownerPhone,
                            onValueChange = { ownerPhone = it.filter { ch -> ch.isDigit() }.take(10) },
                            label = { Text("Your Phone Number (+91)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Auto-Send Channel", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TulaPrimary)
                        Text(
                            "Opens pre-filled message automatically when you save You Gave or You Got (no restricted SMS permission needed).",
                            fontSize = 12.sp,
                            color = TulaMuted
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ProfileSettings.CHANNEL_WHATSAPP to "WhatsApp",
                                ProfileSettings.CHANNEL_SMS to "SMS",
                                ProfileSettings.CHANNEL_OFF to "Off"
                            ).forEach { (id, label) ->
                                FilterChip(
                                    selected = channel == id,
                                    onClick = { channel = id },
                                    label = { Text(label, fontWeight = FontWeight.SemiBold) }
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Message Templates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TulaPrimary)
                        Text(
                            "Placeholders: {customer}  {amount}  {balance}  {business}  {phone}  {date}",
                            fontSize = 11.5.sp,
                            color = TulaMuted
                        )
                        OutlinedTextField(
                            value = gaveTemplate,
                            onValueChange = { gaveTemplate = it },
                            label = { Text("You Gave Message") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = gotTemplate,
                            onValueChange = { gotTemplate = it },
                            label = { Text("You Got Message") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = reminderTemplate,
                            onValueChange = { reminderTemplate = it },
                            label = { Text("Payment Reminder Message") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        Button(
            onClick = {
                vm.updateProfile(
                    ProfileSettings(
                        ownerName = ownerName,
                        ownerPhone = ownerPhone,
                        gaveTemplate = gaveTemplate,
                        gotTemplate = gotTemplate,
                        reminderTemplate = reminderTemplate,
                        autoSendChannel = channel
                    )
                )
                Toast.makeText(ctx, "Profile & messages saved", Toast.LENGTH_SHORT).show()
                onBack()
            },
            colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth().padding(14.dp).height(50.dp)
        ) {
            Text("SAVE PROFILE", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun CallRecordingsScreen(
    customerId: String,
    vm: HisaabKitaabViewModel,
    onBack: () -> Unit
) {
    val customer by vm.observeCustomer(customerId).collectAsState(initial = null)
    val recordings by vm.observeRecordings(customerId).collectAsState(initial = emptyList())
    val safFolder by vm.safFolderUri.collectAsState()
    val ctx = LocalContext.current
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var playingId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activePlayer?.release()
            activePlayer = null
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            vm.saveSafFolderAndScan(uri) { count ->
                Toast.makeText(ctx, "Indexed $count matching recording(s)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val audioPerm = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        android.Manifest.permission.READ_MEDIA_AUDIO
    } else {
        android.Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.autoScanPhoneRecordings { count ->
                Toast.makeText(ctx, "Found $count matching call recording(s)", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(ctx, "Audio permission needed to auto-find call recordings", Toast.LENGTH_SHORT).show()
        }
    }

    val singleAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val c = customer
        if (uri != null && c != null) {
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "CallRecording.m4a"
            vm.attachManualRecording(c, uri, fileName)
        }
    }

    val c = customer ?: return

    Column(Modifier.fillMaxSize().background(TulaBg)) {
        Row(
            Modifier.fillMaxWidth().background(TulaPrimary).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text("Call Recordings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${c.name} • ${Formatters.displayPhone(c.phone)}", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
            }
            IconButton(onClick = { IntentHelpers.openDialer(ctx, c.phone) }) {
                Icon(Icons.Default.Call, contentDescription = "Dial", tint = Color.White)
            }
        }

        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth().padding(12.dp)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Automatic Call Recording Match", fontWeight = FontWeight.Bold, color = TulaPrimary, fontSize = 13.sp)
                Text(
                    "Tap Auto-Find Calls to automatically detect and match call recordings on your phone — no folder browsing needed. Or use Attach Audio for any file.",
                    fontSize = 12.sp,
                    color = TulaMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                                ctx, audioPerm
                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                vm.autoScanPhoneRecordings { count ->
                                    Toast.makeText(ctx, "Found $count matching call recording(s)", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                audioPermLauncher.launch(audioPerm)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TulaPrimary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Auto-Find Calls", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { singleAudioPicker.launch(arrayOf("audio/*")) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Attach Audio", fontSize = 12.sp)
                    }
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize()) {
            items(recordings, key = { it.id }) { rec ->
                RecordingCard(
                    rec = rec,
                    isPlaying = playingId == rec.id,
                    onPlayToggle = {
                        if (playingId == rec.id) {
                            activePlayer?.stop()
                            activePlayer?.release()
                            activePlayer = null
                            playingId = null
                        } else {
                            activePlayer?.release()
                            runCatching {
                                val mp = MediaPlayer().apply {
                                    setDataSource(ctx, Uri.parse(rec.contentUri))
                                    prepare()
                                    setOnCompletionListener {
                                        playingId = null
                                        release()
                                        activePlayer = null
                                    }
                                    start()
                                }
                                activePlayer = mp
                                playingId = rec.id
                            }.onFailure {
                                Toast.makeText(ctx, "Could not play inline — opening externally", Toast.LENGTH_SHORT).show()
                                IntentHelpers.openAudioExternally(ctx, rec.contentUri)
                            }
                        }
                    },
                    onOpenExternal = { IntentHelpers.openAudioExternally(ctx, rec.contentUri) },
                    onNoteChange = { vm.updateRecordingNote(rec, it) },
                    onDelete = { vm.deleteRecording(rec) }
                )
            }
        }
    }
}

@Composable
private fun RecordingCard(
    rec: CallRecordingEntity,
    isPlaying: Boolean,
    onPlayToggle: () -> Unit,
    onOpenExternal: () -> Unit,
    onNoteChange: (String) -> Unit,
    onDelete: () -> Unit
) {
    var note by remember(rec.id) { mutableStateOf(rec.contextNote) }
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(rec.fileName, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${Formatters.formatDateTime(rec.recordedAtMillis)} • ${Formatters.formatDuration(rec.durationSec)}", color = TulaMuted, fontSize = 11.sp)
                }
                IconButton(onClick = onPlayToggle) {
                    Icon(
                        if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Stop" else "Play",
                        tint = TulaPrimary
                    )
                }
                IconButton(onClick = onOpenExternal) {
                    Icon(Icons.Default.OpenInNew, contentDescription = "Open externally", tint = TulaPrimary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = TulaGaveRed)
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = {
                    note = it
                    onNoteChange(it)
                },
                placeholder = { Text("Add context note (what this call was about)…", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
