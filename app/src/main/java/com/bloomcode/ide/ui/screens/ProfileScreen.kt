package com.bloomcode.ide.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bloomcode.ide.rpc.IdeEvent
import com.bloomcode.ide.rpc.ProfileAction
import com.bloomcode.ide.rpc.RpcManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bloomcode.ide.data.*
import com.bloomcode.ide.hub.HubViewModel
import com.bloomcode.ide.ui.IdeViewModel
import com.bloomcode.ide.ui.components.*
import com.bloomcode.ide.ui.theme.Bloom
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date

private fun Context.findActivity(): Activity? { var c = this; while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }; return null }
private fun fmt(ms: Long) = if (ms <= 0) "never" else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))

@Composable
fun ProfileAvatar(p: Profile, size: Dp = 36.dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val photo = remember(p.id, p.photoVersion) { if (p.photoVersion > 0) Avatars.load(ctx, p.id)?.asImageBitmap() else null }
    Box(modifier.size(size).clip(CircleShape).background(Color(ProfileStore.avatarColors[p.colorIndex.mod(ProfileStore.avatarColors.size)])), contentAlignment = Alignment.Center) {
        if (photo != null) Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text(p.emoji.ifBlank { p.initial }, color = Color.White, fontSize = (size.value * 0.45f).sp)
    }
}

/** Full-screen square cropper: drag to move, pinch to zoom. Returns the visible square region. */
@Composable
private fun CropDialog(src: Bitmap, onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableIntStateOf(0) }
    val img = remember(src) { src.asImageBitmap() }
    fun clamp(o: Offset, z: Float): Offset {
        if (box == 0) return o
        val base = box.toFloat() / minOf(src.width, src.height)
        val mx = ((src.width * base * z - box) / 2f).coerceAtLeast(0f)
        val my = ((src.height * base * z - box) / 2f).coerceAtLeast(0f)
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }
    fun crop(): Bitmap {
        val w = src.width; val h = src.height
        val s = (box.toFloat() / minOf(w, h)) * zoom
        val side = (box / s).coerceAtMost(minOf(w, h).toFloat())
        val cx = w / 2f - offset.x / s; val cy = h / 2f - offset.y / s
        val x = (cx - side / 2f).coerceIn(0f, (w - side).coerceAtLeast(0f)).toInt()
        val y = (cy - side / 2f).coerceIn(0f, (h - side).coerceAtLeast(0f)).toInt()
        val sz = side.toInt().coerceAtLeast(1).coerceAtMost(minOf(w - x, h - y))
        return Bitmap.createBitmap(src, x, y, sz, sz)
    }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Drag to move, pinch to zoom", color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).onSizeChanged { box = it.width }
                .pointerInput(Unit) { detectTransformGestures { _, pan, g, _ -> val nz = (zoom * g).coerceIn(1f, 6f); zoom = nz; offset = clamp(offset + pan, nz) } }) {
                Image(img, null, Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y }, contentScale = ContentScale.Crop)
                Canvas(Modifier.fillMaxSize()) { drawCircle(Color.White.copy(alpha = 0.9f), radius = size.minDimension / 2f - 2f, style = Stroke(3f)) }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BloomButton("Cancel", onCancel, secondary = true)
                BloomButton("Use photo", { onDone(crop()) }, icon = Icons.Rounded.Check)
            }
        }
    }
}

/** Profiles, Google sign-in and backups. Everything here works offline except the Google parts. */
@Composable
fun ProfileSection(vm: IdeViewModel, hub: HubViewModel, inset: Dp) {
    val ctx = LocalContext.current
    val c = vm.c
    val scope = rememberCoroutineScope()
    val profiles by c.profiles.profiles.collectAsState()
    val activeId by c.profiles.activeId.collectAsState()
    val active = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
    val s by vm.settings.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var gError by remember { mutableStateOf(c.backupPrefs.lastError.ifEmpty { null }) }
    var lastGoogle by remember { mutableStateOf(c.backupPrefs.lastGoogle) }
    var lastLocal by remember { mutableStateOf(c.backupPrefs.lastLocal) }
    var autoGoogle by remember { mutableStateOf(c.backupPrefs.autoGoogle) }
    var newDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }
    var passDialog by remember { mutableStateOf<String?>(null) }   // "backup" or "restore"
    var passphrase by remember { mutableStateOf("") }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var consentRetry by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun reloadAccount() { hub.reloadAccount() }
    fun ev(a: ProfileAction) = RpcManager.post(IdeEvent.Profile(a))
    fun editProfile(f: (Profile) -> Profile) { c.profiles.updateActive(f); ev(ProfileAction.Edited) }
    var cropSrc by remember { mutableStateOf<Bitmap?>(null) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val bmp = withContext(Dispatchers.IO) { Avatars.decodePicked(ctx, uri) }
            if (bmp == null) info = "Could not read that image." else cropSrc = bmp
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val retry = consentRetry; consentRetry = null
        if (r.resultCode == Activity.RESULT_OK) retry?.invoke() else { busy = false; gError = "Drive access was not granted, so nothing was backed up." }
    }

    /** Gets a Drive token (asking for consent once) and runs [action] with it. */
    fun withDrive(action: suspend (String) -> Unit) {
        busy = true; gError = null
        scope.launch {
            try {
                when (val a = GoogleSync.authorize(ctx)) {
                    is DriveAuth.Token -> { action(a.value); busy = false }
                    is DriveAuth.NeedsConsent -> { consentRetry = { withDrive(action) }; consent.launch(IntentSenderRequest.Builder(a.intent.intentSender).build()) }
                }
            } catch (e: GoogleException) { gError = e.message; busy = false }
            catch (e: java.io.IOException) { gError = "No internet connection. Try again when you are online."; busy = false }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { gError = "Something went wrong (${e.javaClass.simpleName})."; busy = false }
        }
    }

    fun googleBackup() = withDrive { token ->
        val out = ByteArrayOutputStream(); BackupManager(ctx, c).write(out, null)
        GoogleSync.upload(token, out.toByteArray())
        c.backupPrefs.lastGoogle = System.currentTimeMillis(); lastGoogle = c.backupPrefs.lastGoogle; c.backupPrefs.lastError = ""
        ev(ProfileAction.BackedUp); info = "Backed up to your Google Drive (private app folder)."
    }

    fun googleRestore() = withDrive { token ->
        val remote = GoogleSync.latest(token)
        if (remote == null) { info = "No BloomCode backup found in this Google account yet." } else {
            val bytes = GoogleSync.download(token, remote.id)
            info = BackupManager(ctx, c).read(ByteArrayInputStream(bytes), null)
            reloadAccount(); ev(ProfileAction.Restored)
        }
    }

    fun signInGoogle() {
        val act = ctx.findActivity() ?: return
        busy = true; gError = null
        scope.launch {
            try {
                val u = GoogleSync.signIn(act)
                c.profiles.updateActive { it.copy(googleEmail = u.email, name = if (it.name == "Me") u.name else it.name) }
                busy = false; ev(ProfileAction.SignedIn); info = "Signed in as ${u.email}."
                googleBackup()
            } catch (e: GoogleException) { gError = e.message; busy = false }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { gError = "Google sign-in failed (${e.javaClass.simpleName})."; busy = false }
        }
    }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val sum = ctx.contentResolver.openOutputStream(uri)?.use { BackupManager(ctx, c).write(it, passphrase.ifEmpty { null }) }
                c.backupPrefs.lastLocal = System.currentTimeMillis(); lastLocal = c.backupPrefs.lastLocal; ev(ProfileAction.BackupFile)
                info = sum?.let { "Backup saved: ${it.profiles} profile(s), ${it.projects} project(s)" + if (it.withSecrets) ", secrets encrypted with your passphrase." else ". Secrets (tokens, passwords) are NOT included." } ?: "Could not write the file."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { info = "Backup failed: ${e.message ?: e.javaClass.simpleName}" }
            passphrase = ""; busy = false
        }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { pendingRestoreUri = uri; passphrase = ""; passDialog = "restore" } }
    val exportProfile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val o = JSONObject().put("bloomcodeProfile", 1).put("profile", active.copy(googleEmail = "").toJson()).put("settings", c.settingsRepo.exportJson(active.id))
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(o.toString(2).toByteArray()) }
                ev(ProfileAction.Exported); info = "Profile exported (no tokens or passwords)."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { info = "Export failed: ${e.message}" }
        }
    }
    val importProfile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val o = JSONObject(ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) })
                val p = Profile.fromJson(o.getJSONObject("profile"))
                val created = c.profiles.create(p.name + " (imported)")
                c.profiles.update(created.copy(emoji = p.emoji, colorIndex = p.colorIndex, bio = p.bio, discord = p.discord, defaultBranch = p.defaultBranch))
                o.optJSONObject("settings")?.let { c.settingsRepo.importJson(created.id, it) }
                ev(ProfileAction.Imported); info = "Imported as a new profile. Switch to it from the list."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { info = "That file is not a BloomCode profile." }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = inset + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- header ----
        SettingsCard {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ProfileAvatar(active, 56.dp)
                Column(Modifier.weight(1f)) {
                    Text(active.name, style = MaterialTheme.typography.titleLarge)
                    Text(buildList { hub.login?.let { add("@$it") }; if (active.googleEmail.isNotEmpty()) add(active.googleEmail) else add("Local profile (not signed in)") }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    if (active.bio.isNotBlank()) Text(active.bio, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        info?.let { Text(it, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

        // ---- profile list ----
        SectionLabel("Profiles")
        SettingsCard {
            profiles.forEach { p ->
                SettingsRow(Icons.Rounded.Person, p.name, if (p.id == activeId) "Active" else (p.googleEmail.ifEmpty { "Local" }),
                    onClick = { if (p.id != activeId) { c.profiles.switchTo(p.id); reloadAccount(); ev(ProfileAction.Switched); info = "Switched to ${p.name}." } },
                    leading = { ProfileAvatar(p, 36.dp) },
                    trailing = { if (p.id == activeId) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) })
            }
            SettingsRow(Icons.Rounded.Add, "New profile", "Own settings, GitHub login and Hub preferences", onClick = { newDialog = true })
        }

        // ---- edit ----
        SectionLabel("Edit profile")
        SettingsCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                key(active.id) {
                    var name by remember { mutableStateOf(active.name) }
                    var emoji by remember { mutableStateOf(active.emoji) }
                    var bio by remember { mutableStateOf(active.bio) }
                    var discord by remember { mutableStateOf(active.discord) }
                    var branch by remember { mutableStateOf(active.defaultBranch) }
                    var gname by remember { mutableStateOf(s.gitName) }
                    var gemail by remember { mutableStateOf(s.gitEmail) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BloomButton("Change photo", { pickPhoto.launch("image/*") }, icon = Icons.Rounded.PhotoCamera, secondary = true)
                        if (active.photoVersion > 0) BloomButton("Remove photo", {
                            Avatars.file(ctx, active.id).delete(); c.profiles.updateActive { it.copy(photoVersion = 0) }; ev(ProfileAction.PhotoRemoved); info = "Photo removed."
                        }, secondary = true)
                    }
                    BloomTextField(name, { name = it; editProfile { p -> p.copy(name = it.ifBlank { "Me" }) } }, label = "Display name")
                    BloomTextField(emoji, { emoji = it.take(4); editProfile { p -> p.copy(emoji = emoji) } }, label = "Avatar emoji (optional)", placeholder = "e.g. 🌸")
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProfileStore.avatarColors.forEachIndexed { i, col ->
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Color(col)).clickable { editProfile { p -> p.copy(colorIndex = i) } }, contentAlignment = Alignment.Center) {
                                if (active.colorIndex == i) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    BloomTextField(bio, { bio = it.take(160); editProfile { p -> p.copy(bio = bio) } }, label = "Bio", singleLine = false, minLines = 2)
                    BloomTextField(discord, { discord = it.take(100); editProfile { p -> p.copy(discord = discord) } }, label = "Discord link or username")
                    BloomTextField(gname, { gname = it; vm.set(Keys.gitName, it) }, label = "Git name")
                    BloomTextField(gemail, { gemail = it; vm.set(Keys.gitEmail, it) }, label = "Git email")
                    BloomTextField(branch, { branch = it.trim().take(60); editProfile { p -> p.copy(defaultBranch = branch.ifBlank { "main" }) } }, label = "Default branch name")
                    Text("GitHub: " + (hub.login?.let { "@$it (from your GitHub sign-in in the GitHub tab)" } ?: "not signed in"), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                    Text("Theme, accent, editor font, tab size, wrap, Rich Presence privacy, notification toggles and watched repos are saved separately for each profile.", style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)
                }
            }
        }

        // ---- Google ----
        if (GoogleSync.available) {
            SectionLabel("Google account and cloud backup")
            SettingsCard {
                if (active.googleEmail.isEmpty()) {
                    SettingsRow(Icons.Rounded.Cloud, if (busy) "Please wait…" else "Sign in with Google", "Optional. Backs up your profile and projects to a private Drive app folder and lets you restore after a reinstall.", onClick = if (busy) null else ({ signInGoogle() }))
                } else {
                    SettingsRow(Icons.Rounded.CloudDone, active.googleEmail, "Last Google backup: ${fmt(lastGoogle)}")
                    SettingsRow(Icons.Rounded.CloudUpload, "Back up now", null, onClick = if (busy) null else ({ googleBackup() }))
                    SettingsRow(Icons.Rounded.CloudDownload, "Restore from Google", "Replaces this device's profiles, settings and projects with the cloud copy", onClick = if (busy) null else ({ googleRestore() }))
                    SwitchRow(Icons.Rounded.Sync, "Automatic backup", "After changes and when you leave the app (at most every couple of minutes)", autoGoogle, { autoGoogle = it; c.backupPrefs.autoGoogle = it })
                    SettingsRow(Icons.AutoMirrored.Rounded.Logout, "Sign out of Google", "Keeps your local data. The cloud copy stays in your Drive.", onClick = { c.profiles.updateActive { it.copy(googleEmail = "") }; info = "Signed out. Your profile stays on this device." })
                }
            }
            gError?.let { Text(it, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }

        // ---- local backup ----
        SectionLabel("Backup file (any location, even Google Drive)")
        SettingsCard {
            SettingsRow(Icons.Rounded.Save, "Create backup file", "Last: ${fmt(lastLocal)}", onClick = if (busy) null else ({ passphrase = ""; passDialog = "backup" }))
            SettingsRow(Icons.Rounded.RestorePage, "Restore from backup file", null, onClick = if (busy) null else ({ openBackup.launch(arrayOf("application/zip", "application/octet-stream")) }))
        }
        Text("A backup contains: all profiles, their settings, Hub preferences (watched repos, notification toggles), the offline commit queue and your project files (without node_modules, .env and key files). " +
            "GitHub tokens and passwords are NOT included, unless you type a passphrase when creating the file: then they are added, encrypted with AES-256 (key from your passphrase, PBKDF2, 200 000 rounds). Google cloud backups never include secrets.",
            Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodySmall, color = Bloom.colors.muted)

        SectionLabel("This profile")
        SettingsCard {
            SettingsRow(Icons.Rounded.IosShare, "Export profile (JSON)", "Profile and settings only, no secrets", onClick = { exportProfile.launch("bloomcode-profile-${active.name.lowercase().replace(Regex("[^a-z0-9]+"), "-")}.json") })
            SettingsRow(Icons.Rounded.FileOpen, "Import profile (JSON)", "Adds it as a new profile", onClick = { importProfile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
            if (profiles.size > 1) SettingsRow(Icons.Rounded.Delete, "Delete this profile", "Removes its settings and GitHub login from this device", onClick = { deleteDialog = true }, destructive = true)
        }
    }

    cropSrc?.let { src ->
        CropDialog(src, onCancel = { cropSrc = null }) { square ->
            cropSrc = null
            scope.launch {
                withContext(Dispatchers.IO) { Avatars.save(ctx, active.id, square) }
                c.profiles.updateActive { it.copy(photoVersion = System.currentTimeMillis()) }
                ev(ProfileAction.PhotoChanged); info = "Profile photo saved."
            }
        }
    }
    if (newDialog) InputDialog("New profile", "", "Create", { c.profiles.switchTo(c.profiles.create(it).id); reloadAccount(); ev(ProfileAction.Created); newDialog = false }, { newDialog = false }, placeholder = "Profile name")
    if (deleteDialog) ConfirmDialog("Delete \"${active.name}\"?", "Its settings, GitHub login and Hub preferences are removed from this device. Projects are shared and stay.", "Delete",
        { c.profiles.delete(active.id); reloadAccount(); ev(ProfileAction.Deleted); deleteDialog = false }, { deleteDialog = false }, destructive = true)
    passDialog?.let { mode ->
        InputDialog(if (mode == "backup") "Backup passphrase (optional)" else "Backup passphrase", "", if (mode == "backup") "Choose location" else "Restore",
            onConfirm = { pw ->
                passphrase = pw; passDialog = null
                if (mode == "backup") createBackup.launch("bloomcode-backup-${java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(Date())}.zip")
                else pendingRestoreUri?.let { uri -> scope.launch {
                    busy = true
                    try { info = ctx.contentResolver.openInputStream(uri)!!.use { BackupManager(ctx, c).read(it, pw.ifEmpty { null }) }; reloadAccount(); ev(ProfileAction.Restored) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { info = "Restore failed: ${e.message ?: e.javaClass.simpleName}" }
                    busy = false
                } }
            },
            onDismiss = { passDialog = null }, placeholder = "Leave empty for no secrets", secret = true,
            message = if (mode == "backup") "With a passphrase, GitHub tokens and other secrets are included, encrypted. Leave it empty to exclude all secrets. You cannot recover the secrets if you forget the passphrase." else "Only needed if the backup was made with a passphrase.")
    }
}

/** Shown once on a fresh install: continue locally or restore from Google. */
@Composable
fun WelcomeSheet(vm: IdeViewModel, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val c = vm.c
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf<(() -> Unit)?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val rr = retry; retry = null
        if (r.resultCode == Activity.RESULT_OK) rr?.invoke() else { busy = false; msg = "Drive access was not granted." }
    }
    fun restore() {
        busy = true; msg = null
        scope.launch {
            try {
                when (val a = GoogleSync.authorize(ctx)) {
                    is DriveAuth.NeedsConsent -> { retry = { restore() }; consent.launch(IntentSenderRequest.Builder(a.intent.intentSender).build()) }
                    is DriveAuth.Token -> {
                        val r = GoogleSync.latest(a.value)
                        if (r == null) { msg = "Signed in, but this account has no BloomCode backup yet. You can continue with a new local profile." ; busy = false }
                        else { val res = BackupManager(ctx, c).read(ByteArrayInputStream(GoogleSync.download(a.value, r.id)), null); c.backupPrefs.welcomeDone = true; vm.toast(res); onDone() }
                    }
                }
            } catch (e: GoogleException) { msg = e.message; busy = false } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { msg = "Could not restore (${e.javaClass.simpleName})."; busy = false }
        }
    }
    fun signIn() {
        val act = ctx.findActivity() ?: return
        busy = true; msg = null
        scope.launch {
            try { val u = GoogleSync.signIn(act); c.profiles.updateActive { it.copy(googleEmail = u.email, name = if (it.name == "Me") u.name else it.name) }; restore() }
            catch (e: GoogleException) { msg = e.message; busy = false } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { msg = "Google sign-in failed (${e.javaClass.simpleName})."; busy = false }
        }
    }
    BloomSheet(onDismiss = { c.backupPrefs.welcomeDone = true; onDone() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            com.bloomcode.ide.ui.components.BloomMascot(size = 168.dp, calm = true)
            Text("Welcome to BloomCode!", style = MaterialTheme.typography.headlineSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text("Everything works without an account: your profile and projects stay on this phone. Signing in with Google is optional and lets you back up to your own Drive and restore after a reinstall.", style = MaterialTheme.typography.bodyMedium, color = Bloom.colors.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (GoogleSync.available) BloomButton(if (busy) "Please wait…" else "Sign in with Google and restore", { signIn() }, Modifier.fillMaxWidth(), enabled = !busy, icon = Icons.Rounded.Cloud)
            BloomButton("Continue without signing in", { c.backupPrefs.welcomeDone = true; onDone() }, Modifier.fillMaxWidth(), secondary = true, enabled = !busy)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Privacy Policy",
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://bloomcodeapp.vercel.app/privacy.html"))) },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text("  ·  ", style = MaterialTheme.typography.labelMedium, color = Bloom.colors.muted)
                Text(
                    "Terms of Service",
                    modifier = Modifier.clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://bloomcodeapp.vercel.app/terms.html"))) },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            msg?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(16.dp))
        }
    }
}
