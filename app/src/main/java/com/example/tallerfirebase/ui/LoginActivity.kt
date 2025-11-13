package com.example.tallerfirebase.ui

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.tallerfirebase.R
import com.google.firebase.auth.FirebaseAuth

class LoginActivity : AppCompatActivity() {
    private lateinit var auth: FirebaseAuth

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            Log.d("LoginActivity", "Setting content view...")
            setContentView(R.layout.activity_login)

            Log.d("LoginActivity", "Initializing Firebase...")
            auth = FirebaseAuth.getInstance()

            Log.d("LoginActivity", "Setting up click listeners...")
            findViewById<Button>(R.id.btnLogin).setOnClickListener {
                val email = findViewById<EditText>(R.id.etEmail).text.toString().trim()
                val pass = findViewById<EditText>(R.id.etPassword).text.toString().trim()

                if (email.isEmpty() || pass.isEmpty()) {
                    Toast.makeText(this, "Completa email y contraseña", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                auth.signInWithEmailAndPassword(email, pass).addOnCompleteListener {
                    if (it.isSuccessful) {
                        startActivity(Intent(this, MainMenuActivity::class.java))
                        finish()
                    } else {
                        Toast.makeText(this, "Error: ${it.exception?.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }

            findViewById<Button>(R.id.btnGoRegister).setOnClickListener {
                startActivity(Intent(this, RegisterActivity::class.java))
            }

        } catch (e: Exception) {
            Log.e("LoginActivity", "Error in onCreate: ${e.message}", e)
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}