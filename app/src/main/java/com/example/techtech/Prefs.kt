package com.example.techtech

import android.content.Context

// small settings are kept in SharedPreferences, everything else is in the database
class Prefs(context: Context) {

    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var gestures: Boolean
        get() = sp.getBoolean("gestures", true)
        set(value) = sp.edit().putBoolean("gestures", value).apply()

    var earSpeak: Boolean
        get() = sp.getBoolean("ear_speak", true)
        set(value) = sp.edit().putBoolean("ear_speak", value).apply()

    // how far the phone has to be tilted (m/s2 on the x axis), bigger = harder
    var tilt: Float
        get() = sp.getFloat("tilt", 7f)
        set(value) = sp.edit().putFloat("tilt", value).apply()

    var voice: String
        get() = sp.getString("voice", "UK") ?: "UK"
        set(value) = sp.edit().putString("voice", value).apply()

    var batterySaver: Boolean
        get() = sp.getBoolean("battery_saver", true)
        set(value) = sp.edit().putBoolean("battery_saver", value).apply()
}
