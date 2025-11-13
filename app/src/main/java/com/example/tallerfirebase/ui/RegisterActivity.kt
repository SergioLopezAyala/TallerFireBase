// app/src/main/java/com/example/tallerfirebase/ui/RegisterActivity.kt
package com.example.tallerfirebase.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.tallerfirebase.databinding.ActivityRegisterBinding
import com.example.tallerfirebase.modelo.User // ajusta el paquete del modelo si es distinto
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase

class RegisterActivity : AppCompatActivity() {
    private lateinit var b: ActivityRegisterBinding
    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseDatabase.getInstance().reference }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityRegisterBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnRegister.setOnClickListener {
            val name = b.etName.text.toString().trim()
            val phone = b.etPhone.text.toString().trim()
            val email = b.etEmail.text.toString().trim()
            val pass = b.etPassword.text.toString().trim()

            if (name.isEmpty() || phone.isEmpty() || email.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, "Completa todos los campos", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            auth.createUserWithEmailAndPassword(email, pass).addOnCompleteListener { res ->
                if (res.isSuccessful) {
                    val uid = auth.currentUser!!.uid
                    val u = User(
                        uid = uid,
                        name = name,
                        email = email,
                        phone = phone,
                        online = false,
                        lat = 0.0,
                        lng = 0.0,
                        photoUrl = ""
                    )
                    db.child("users").child(uid).setValue(u).addOnCompleteListener {
                        startActivity(Intent(this, MainMenuActivity::class.java))
                        finish()
                    }
                } else {
                    Toast.makeText(this, res.exception?.localizedMessage, Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
