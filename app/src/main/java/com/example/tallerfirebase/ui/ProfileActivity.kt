// app/src/main/java/com/example/tallerfirebase/ui/ProfileActivity.kt
package com.example.tallerfirebase.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.FileProvider
import com.bumptech.glide.Glide
import com.example.tallerfirebase.databinding.ActivityProfileBinding
import com.example.tallerfirebase.modelo.User
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import com.google.firebase.storage.FirebaseStorage
import java.io.File

class ProfileActivity : AppCompatActivity() {
    private lateinit var b: ActivityProfileBinding
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseDatabase.getInstance().reference }
    private val storage by lazy { FirebaseStorage.getInstance().reference }

    private var photoUri: Uri? = null

    // Pide permiso y, si lo otorgan, abre la cámara
    private val cameraPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else Toast.makeText(this, "Permiso de cámara denegado", Toast.LENGTH_SHORT).show()
    }

    // Lanza la cámara con un Uri NO nulo
    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok && photoUri != null) {
            b.ivPhoto.setImageURI(photoUri) // setImageURI admite Uri?
            uploadPhoto(photoUri!!)         // aquí ya no será null
        } else {
            Toast.makeText(this, "No se capturó foto", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(b.root)

        val uid = auth.currentUser?.uid ?: return
        db.child("users").child(uid).addListenerForSingleValueEvent(object: ValueEventListener{
            override fun onDataChange(s: DataSnapshot) {
                val u = s.getValue(User::class.java) ?: return
                b.etName.setText(u.name)
                b.etPhone.setText(u.phone)
                b.etEmail.setText(u.email)
                if (u.photoUrl.isNotBlank())
                    Glide.with(this@ProfileActivity).load(u.photoUrl).into(b.ivPhoto)
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        b.btnSaveProfile.setOnClickListener {
            val name = b.etName.text.toString().trim()
            val phone = b.etPhone.text.toString().trim()
            db.child("users").child(uid).child("name").setValue(name)
            db.child("users").child(uid).child("phone").setValue(phone)
            Toast.makeText(this, "Guardado", Toast.LENGTH_SHORT).show()
        }

        b.btnTakePhoto.setOnClickListener {
            // Si ya tenemos permiso, abrimos cámara; si no, lo pedimos
            if (hasCameraPermission()) openCamera() else cameraPerm.launch(Manifest.permission.CAMERA)
        }

        b.btnChangePassword.setOnClickListener {
            val newPass = b.etNewPassword.text.toString()
            if (newPass.length < 6) { Toast.makeText(this, "Mínimo 6 caracteres", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            auth.currentUser?.updatePassword(newPass)?.addOnCompleteListener {
                if (it.isSuccessful) Toast.makeText(this, "Contraseña actualizada", Toast.LENGTH_SHORT).show()
                else Toast.makeText(this, it.exception?.localizedMessage, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun hasCameraPermission(): Boolean =
        ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    // Crea el archivo + Uri NO nula y lanza la cámara
    private fun openCamera() {
        val f = File.createTempFile("profile_", ".jpg", cacheDir)
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", f)
        photoUri = uri
        takePicture.launch(uri) // ← aquí ya es Uri (no nullable)
    }

    private fun uploadPhoto(uri: Uri) {
        val uid = auth.currentUser?.uid ?: return
        val ref = storage.child("profiles/$uid.jpg")
        ref.putFile(uri)
            .continueWithTask { ref.downloadUrl }
            .addOnSuccessListener { url ->
                db.child("users").child(uid).child("photoUrl").setValue(url.toString())
                Toast.makeText(this, "Foto actualizada", Toast.LENGTH_SHORT).show()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Error subiendo foto: ${it.localizedMessage}", Toast.LENGTH_LONG).show()
            }
    }
}
