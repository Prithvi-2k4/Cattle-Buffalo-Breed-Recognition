package com.example.bovinescanner

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.util.Locale

class LocationHelper(private val context: Context) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(context)
    private val prefs = context.getSharedPreferences("bovine_prefs", Context.MODE_PRIVATE)

    fun getCachedState(): String? = prefs.getString("user_state", null)

    fun setManualState(state: String) {
        prefs.edit().putString("user_state", state).putBoolean("manual_override", true).apply()
    }

    fun isManualOverride(): Boolean = prefs.getBoolean("manual_override", false)

    @SuppressLint("MissingPermission")
    fun fetchAndCacheState(onResult: (String?) -> Unit) {
        if (isManualOverride()) {
            onResult(getCachedState())
            return
        }

        try {
            fusedLocationClient.getCurrentLocation(
                Priority.PRIORITY_LOW_POWER,
                CancellationTokenSource().token
            ).addOnSuccessListener { location ->
                if (location != null) {
                    try {
                        val geocoder = Geocoder(context, Locale.ENGLISH)
                        if (Build.VERSION.SDK_INT >= 33) {
                            geocoder.getFromLocation(location.latitude, location.longitude, 1) { addresses ->
                                val state = addresses.firstOrNull()?.adminArea
                                if (state != null) prefs.edit().putString("user_state", state).apply()
                                onResult(state)
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                            val state = addresses?.firstOrNull()?.adminArea
                            if (state != null) prefs.edit().putString("user_state", state).apply()
                            onResult(state)
                        }
                    } catch (e: Exception) {
                        onResult(getCachedState())
                    }
                } else {
                    onResult(getCachedState())
                }
            }.addOnFailureListener {
                onResult(getCachedState())
            }
        } catch (e: SecurityException) {
            onResult(getCachedState())
        }
    }

    companion object {
        val INDIAN_STATES = listOf(
            "Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar",
            "Chhattisgarh", "Goa", "Gujarat", "Haryana", "Himachal Pradesh",
            "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra",
            "Manipur", "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab",
            "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana", "Tripura",
            "Uttar Pradesh", "Uttarakhand", "West Bengal"
        )
    }
}
