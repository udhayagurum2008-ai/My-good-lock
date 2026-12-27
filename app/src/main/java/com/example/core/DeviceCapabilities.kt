package com.example.core

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.biometrics.BiometricManager
import android.os.Build

data class DeviceCapabilitySnapshot(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val sdkInt: Int,
    val hasAccelerometer: Boolean,
    val hasGyroscope: Boolean,
    val biometricStatusLabel: String,
    val isBiometricReady: Boolean,
)

class DeviceCapabilities(private val context: Context) {

    fun inspect(): DeviceCapabilitySnapshot {
        val sensorManager = context.getSystemService(SensorManager::class.java)
        val hasAccelerometer = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
        }.getOrDefault(false)
        val hasGyroscope = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null
        }.getOrDefault(false)

        val (bioReady, bioLabel) = checkBiometrics()

        return DeviceCapabilitySnapshot(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            hasAccelerometer = hasAccelerometer,
            hasGyroscope = hasGyroscope,
            biometricStatusLabel = bioLabel,
            isBiometricReady = bioReady,
        )
    }

    fun checkBiometrics(): Pair<Boolean, String> {
        return runCatching {
            val mgr = context.getSystemService(BiometricManager::class.java)
                ?: return@runCatching false to "Unavailable"
            when (mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
                BiometricManager.BIOMETRIC_SUCCESS -> true to "Ready"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> false to "No fingerprint enrolled"
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> false to "Not supported"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> false to "Busy / unavailable"
                else -> false to "Unavailable"
            }
        }.getOrDefault(false to "Unavailable")
    }
}
