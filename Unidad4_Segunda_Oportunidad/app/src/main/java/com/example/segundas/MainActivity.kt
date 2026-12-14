@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.segundas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.segundas.ui.theme.SegundasTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.crashlytics.FirebaseCrashlytics

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseApp.initializeApp(this)
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
            PlayIntegrityAppCheckProviderFactory.getInstance()
        )
        setContent { SegundasTheme { ContactosApp() } }
    }
}

private data class Contacto(
    val id: String = "",
    val nombre: String = "", val apellido: String = "", val telefono: String = "",
    val correo: String = "", val empresa: String = "", val estado: String = "",
    val ciudad: String = "", val direccion: String = "", val codigoPostal: String = ""
) {
    fun toMap(uid: String) = mapOf(
        "userId" to uid, "nombre" to nombre.trim(), "apellido" to apellido.trim(),
        "telefono" to telefono.trim(), "correo" to correo.trim(), "empresa" to empresa.trim(),
        "estado" to estado.trim(), "ciudad" to ciudad.trim(), "direccion" to direccion.trim(),
        "codigoPostal" to codigoPostal.trim()
    )
    companion object {
        fun from(id: String, m: Map<String, Any>) = Contacto(
            id, m["nombre"] as? String ?: "", m["apellido"] as? String ?: "",
            m["telefono"] as? String ?: "", m["correo"] as? String ?: "",
            m["empresa"] as? String ?: "", m["estado"] as? String ?: "",
            m["ciudad"] as? String ?: "", m["direccion"] as? String ?: "",
            m["codigoPostal"] as? String ?: ""
        )
    }
}

@Composable
private fun ContactosApp() {
    val auth = remember { FirebaseAuth.getInstance() }
    val db = remember { FirebaseFirestore.getInstance() }
    var user by remember { mutableStateOf(auth.currentUser) }
    var listener by remember { mutableStateOf<ListenerRegistration?>(null) }
    var contactos by remember { mutableStateOf<List<Contacto>>(emptyList()) }
    var editando by remember { mutableStateOf<Contacto?>(null) }
    var error by remember { mutableStateOf("") }
    var cargando by remember { mutableStateOf(false) }
    DisposableEffect(auth) {
        val authListener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(authListener)
        onDispose { auth.removeAuthStateListener(authListener); listener?.remove() }
    }
    LaunchedEffect(user?.uid) {
        listener?.remove()
        val uid = user?.uid ?: return@LaunchedEffect
        listener = db.collection("contactos").whereEqualTo("userId", uid)
            .addSnapshotListener { snapshot, e ->
                if (e != null) { error = e.localizedMessage ?: "No se pudieron cargar los contactos"; return@addSnapshotListener }
                contactos = snapshot?.documents?.mapNotNull { doc ->
                    doc.data?.let { Contacto.from(doc.id, it) }
                }?.sortedBy { it.apellido.lowercase() } ?: emptyList()
            }
    }

    MaterialTheme {
        Scaffold(topBar = {
            TopAppBar(title = { Text(if (user == null) "Agenda segura" else "Mis contactos") },
                actions = { if (user != null) TextButton(onClick = { auth.signOut(); editando = null }) { Text("Cerrar sesión") } })
        }) { padding ->
            if (user == null) AuthScreen(Modifier.padding(padding), error, { error = it }, { email, pass, register ->
                cargando = true
                val task = if (register) auth.createUserWithEmailAndPassword(email, pass)
                           else auth.signInWithEmailAndPassword(email, pass)
                task.addOnCompleteListener { cargando = false; if (!it.isSuccessful) error = it.exception?.localizedMessage ?: "Error de autenticación" else error = "" }
            }, cargando)
            else if (editando != null) ContactoForm(Modifier.padding(padding), editando!!,
                onCancel = { editando = null }, onSave = { c ->
                    val uid = user?.uid ?: return@ContactoForm
                    cargando = true; error = ""
                    val ref = db.collection("contactos")
                    val task = if (c.id.isBlank()) ref.add(c.toMap(uid)) else ref.document(c.id).set(c.toMap(uid))
                    task.addOnCompleteListener { cargando = false
                        if (it.isSuccessful) editando = null else error = it.exception?.localizedMessage ?: "No se pudo guardar" }
                }, cargando = cargando, error = error)
            else ContactList(Modifier.padding(padding), contactos, error,
                onAdd = { editando = Contacto() }, onEdit = { editando = it },
                onDelete = { c -> db.collection("contactos").document(c.id).delete().addOnFailureListener { error = it.localizedMessage ?: "No se pudo borrar" } },
                onCrash = { FirebaseCrashlytics.getInstance().log("Prueba manual solicitada por el usuario"); throw RuntimeException("Prueba intencional de Crashlytics") })
        }
    }
}

@Composable
private fun AuthScreen(modifier: Modifier, error: String, onError: (String) -> Unit,
                       onSubmit: (String, String, Boolean) -> Unit, loading: Boolean) {
    var email by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    var register by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Agenda de contactos", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp)); Text("Inicia sesión o crea una cuenta para administrar tus registros.")
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Correo electrónico") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(pass, { pass = it }, label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(), singleLine = true)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Button(enabled = !loading && email.isNotBlank() && pass.length >= 6, modifier = Modifier.fillMaxWidth(), onClick = {
            onError(""); onSubmit(email.trim(), pass, register)
        }) { Text(if (loading) "Procesando…" else if (register) "Crear cuenta" else "Iniciar sesión") }
        TextButton(onClick = { register = !register; onError("") }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(if (register) "Ya tengo cuenta · Iniciar sesión" else "Crear cuenta nueva")
        }
    }
}

private val campos = listOf(
    "nombre" to "👤 Nombre", "apellido" to "🪪 Apellido", "telefono" to "📞 Teléfono",
    "correo" to "✉️ Correo electrónico", "empresa" to "🏢 Empresa", "estado" to "🗺️ Estado",
    "ciudad" to "🏙️ Ciudad", "direccion" to "📍 Dirección", "codigoPostal" to "📮 Código Postal"
)

@Composable
private fun ContactoForm(modifier: Modifier, original: Contacto, onCancel: () -> Unit,
                         onSave: (Contacto) -> Unit, cargando: Boolean, error: String) {
    val values = remember(original.id) { mutableStateMapOf<String, String>().apply { campos.forEach { (key, _) -> put(key, when(key) {
        "nombre" -> original.nombre; "apellido" -> original.apellido; "telefono" -> original.telefono
        "correo" -> original.correo; "empresa" -> original.empresa; "estado" -> original.estado
        "ciudad" -> original.ciudad; "direccion" -> original.direccion; else -> original.codigoPostal
    }) } } }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(if (original.id.isBlank()) "Nuevo contacto" else "Editar contacto", style = MaterialTheme.typography.headlineSmall)
        campos.forEach { (key, label) -> OutlinedTextField(value = values[key].orEmpty(), onValueChange = { values[key] = it }, label = { Text(label) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true) }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancelar") }
            Button(enabled = !cargando && values["nombre"].orEmpty().isNotBlank(), onClick = {
                onSave(Contacto(original.id, values["nombre"].orEmpty(), values["apellido"].orEmpty(), values["telefono"].orEmpty(), values["correo"].orEmpty(), values["empresa"].orEmpty(), values["estado"].orEmpty(), values["ciudad"].orEmpty(), values["direccion"].orEmpty(), values["codigoPostal"].orEmpty()))
            }, modifier = Modifier.weight(1f)) { Text(if (cargando) "Guardando…" else "Guardar") }
        }
    }
}

@Composable
private fun ContactList(modifier: Modifier, contactos: List<Contacto>, error: String,
                        onAdd: () -> Unit, onEdit: (Contacto) -> Unit, onDelete: (Contacto) -> Unit, onCrash: () -> Unit) {
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAdd, modifier = Modifier.weight(1f)) { Text("＋ Nuevo contacto") }
            OutlinedButton(onClick = onCrash) { Text("Probar Crashlytics") }
        }
        Text("${contactos.size} registros · cada cuenta ve solo sus contactos", style = MaterialTheme.typography.bodySmall)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
        if (contactos.isEmpty()) Text("Aún no hay contactos. Pulsa «Nuevo contacto» para agregar uno.", modifier = Modifier.padding(top = 24.dp))
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(contactos, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${c.nombre} ${c.apellido}".trim(), style = MaterialTheme.typography.titleMedium)
                        val detail = listOf("📞 ${c.telefono}", "✉️ ${c.correo}", "🏢 ${c.empresa}", "📍 ${c.ciudad}, ${c.estado}", "🏠 ${c.direccion}", "📮 ${c.codigoPostal}").filterNot { it.endsWith(" ") || it == "📞 " || it == "✉️ " || it == "🏢 " || it == "📍 , " || it == "🏠 " || it == "📮 " }
                        detail.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onEdit(c) }) { Text("Editar") }
                            TextButton(onClick = { onDelete(c) }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
}





