package com.example.tallerfirebase.modelo

data class User(
    var uid: String = "",
    var name: String = "",
    var email: String = "",
    var phone: String = "",
    var online: Boolean = false,
    var lat: Double = 0.0,
    var lng: Double = 0.0,
    var photoUrl: String = ""
)
