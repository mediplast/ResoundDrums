package com.resounddrum.app

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class MediaItem(
    val id: String = "",
    val name: String = "",
    val url: String = "",
    val type: String = "",
    val ownerUid: String = "",
    val createdAt: Long = 0L
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ResoundApp() }
    }
}

@Composable
fun ResoundApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var isAdmin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            if (user == null) {
                LoginScreen(
                    busy = busy,
                    message = message,
                    onLogin = { email, password ->
                        scope.launch {
                            busy = true
                            message = ""
                            try {
                                auth.signInWithEmailAndPassword(email.trim(), password).await()
                                user = auth.currentUser
                                isAdmin = auth.currentUser?.getIdToken(true)?.await()
                                    ?.claims?.get("admin") == true
                            } catch (e: Exception) { message = e.localizedMessage ?: "Login failed" }
                            busy = false
                        }
                    }
                )
            } else {
                LaunchedEffect(user?.uid) {
                    isAdmin = try {
                        user?.getIdToken(true)?.await()?.claims?.get("admin") == true
                    } catch (_: Exception) { false }
                }
                HomeScreen(
                    email = user?.email ?: "",
                    isAdmin = isAdmin,
                    busy = busy,
                    message = message,
                    onLogout = {
                        auth.signOut()
                        user = null
                        isAdmin = false
                    },
                    onCreateUser = { email, password, displayName ->
                        scope.launch {
                            busy = true
                            message = ""
                            try {
                                FirebaseFunctions.getInstance().getHttpsCallable("createUser")
                                    .call(mapOf("email" to email.trim(), "password" to password, "displayName" to displayName))
                                    .await()
                                message = "Account created for $email"
                            } catch (e: Exception) { message = e.localizedMessage ?: "Could not create account" }
                            busy = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun LoginScreen(busy: Boolean, message: String, onLogin: (String, String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.LibraryMusic, null, Modifier.size(72.dp))
        Text("RESOUND DRUM", style = MaterialTheme.typography.headlineMedium)
        Text("Private media storage", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(28.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Button(onClick = { onLogin(email, password) }, enabled = !busy && email.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Sign in")
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        Text("Accounts are created by the Resound Drum administrator.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 24.dp))
    }
}

@Composable
fun HomeScreen(
    email: String, isAdmin: Boolean, busy: Boolean, message: String,
    onLogout: () -> Unit,
    onCreateUser: (String, String, String) -> Unit
) {
    val context = LocalContext.current
    var showCreate by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val mime = context.contentResolver.getType(uri)
                if (mime?.startsWith("video/") == true) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        if (duration > 300_000L) {
                            android.widget.Toast.makeText(context, "Maximum video length is 5 minutes.", android.widget.Toast.LENGTH_LONG).show()
                        } else uploadMedia(context, uri, mime) { }
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(context, "Could not read video duration.", android.widget.Toast.LENGTH_LONG).show()
                    } finally { retriever.release() }
                } else if (mime?.startsWith("image/") == true) {
                    uploadMedia(context, uri, mime) { }
                } else {
                    android.widget.Toast.makeText(context, "Choose an image or video.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        FirebaseFirestore.getInstance().collection("media").orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snap, _ ->
                items = snap?.documents?.mapNotNull { d ->
                    d.toObject(MediaItem::class.java)?.copy(id = d.id)
                } ?: emptyList()
                loading = false
            }
    }

    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("RESOUND DRUM", style = MaterialTheme.typography.headlineSmall)
                Text(email, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onLogout) { Icon(Icons.Default.Logout, "Sign out") }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { picker.launch("*/*") }, modifier = Modifier.weight(1f), enabled = !busy) {
                Icon(Icons.Default.CloudUpload, null); Spacer(Modifier.width(6.dp)); Text("Upload")
            }
            if (isAdmin) OutlinedButton(onClick = { showCreate = true }) {
                Icon(Icons.Default.PersonAdd, null); Spacer(Modifier.width(5.dp)); Text("Add user")
            }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        Text("Shared library", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
        if (loading) CircularProgressIndicator()
        else if (items.isEmpty()) Text("No uploads yet. Add your first photo or video.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.type == "video") Icons.Default.VideoLibrary else Icons.Default.Image, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, maxLines = 1)
                            Text("${item.type.uppercase()} • ${item.ownerUid.take(8)}", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(item.url))) } }) {
                            Icon(Icons.Default.OpenInNew, "Open")
                        }
                    }
                }
            }
        }
        Text("Video limit: 5 minutes per upload.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
    if (showCreate) CreateUserDialog(
        onDismiss = { showCreate = false },
        onCreate = { e, p, n -> onCreateUser(e, p, n); showCreate = false }
    )
}

@Composable
fun CreateUserDialog(onDismiss: () -> Unit, onCreate: (String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create user account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Full name") })
                OutlinedTextField(email, { email = it }, label = { Text("Email") })
                OutlinedTextField(password, { password = it }, label = { Text("Temporary password") })
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(email, password, name) }, enabled = email.isNotBlank() && password.length >= 6) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

suspend fun uploadMedia(context: android.content.Context, uri: Uri, mime: String, done: (Boolean) -> Unit) {
    try {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val fileName = "upload_${System.currentTimeMillis()}_${UUID.randomUUID()}"
        val type = if (mime.startsWith("video/")) "video" else "image"
        val ref = FirebaseStorage.getInstance().reference.child("media/$uid/$fileName")
        ref.putFile(uri).await()
        val url = ref.downloadUrl.await().toString()
        FirebaseFirestore.getInstance().collection("media").add(
            mapOf(
                "name" to (context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val index = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && index >= 0) c.getString(index) else fileName
                } ?: fileName),
                "url" to url,
                "type" to type,
                "ownerUid" to uid,
                "createdAt" to System.currentTimeMillis()
            )
        ).await()
        android.widget.Toast.makeText(context, "Upload complete", android.widget.Toast.LENGTH_SHORT).show()
        done(true)
    } catch (e: Exception) {
        android.widget.Toast.makeText(context, e.localizedMessage ?: "Upload failed", android.widget.Toast.LENGTH_LONG).show()
        done(false)
    }
}
