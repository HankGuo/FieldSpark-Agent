package com.example.minicpm_v_demo.field

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.ExifInterface
import androidx.core.content.ContextCompat
import java.io.ByteArrayInputStream

/** Coordinates extracted from GPS provider or photo EXIF tags. */
data class GeoSnapshot(
    val latitude: Double?,
    val longitude: Double?,
    val altitude: Double?,
    val sourceLabel: String,
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null
}

/**
 * Reads offline GPS coordinates (works with cellular/Wi-Fi disabled) and JPEG EXIF GPS tags.
 */
object FieldLocationHelper {

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    fun resolveBestGeo(context: Context, imageBytes: ByteArray?): GeoSnapshot {
        // 1. Prefer EXIF GPS directly from the captured image if present.
        if (imageBytes != null) {
            extractFromExif(imageBytes)?.let { return it }
        }

        // 2. Fallback to device GPS / passive provider (works offline outdoors).
        if (!hasLocationPermission(context)) {
            return GeoSnapshot(null, null, null, "未授予定位权限（可手填点位名）")
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return GeoSnapshot(null, null, null, "设备无定位服务")

        val candidates = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).mapNotNull { provider ->
            runCatching {
                if (lm.isProviderEnabled(provider)) lm.getLastKnownLocation(provider) else null
            }.getOrNull()
        }
        val best: Location? = candidates.maxByOrNull { it.time }
        return if (best != null) {
            GeoSnapshot(
                latitude = best.latitude,
                longitude = best.longitude,
                altitude = if (best.hasAltitude()) best.altitude else null,
                sourceLabel = "设备GPS (${best.provider})",
            )
        } else {
            GeoSnapshot(null, null, null, "卫星定位搜星中（可手填点位牌号）")
        }
    }

    private fun extractFromExif(imageBytes: ByteArray): GeoSnapshot? = runCatching {
        ByteArrayInputStream(imageBytes).use { ins ->
            val exif = ExifInterface(ins)
            val latLon = FloatArray(2)
            if (exif.getLatLong(latLon)) {
                val alt = exif.getAltitude(Double.NaN).takeIf { !it.isNaN() }
                GeoSnapshot(
                    latitude = latLon[0].toDouble(),
                    longitude = latLon[1].toDouble(),
                    altitude = alt,
                    sourceLabel = "照片EXIF坐标",
                )
            } else {
                null
            }
        }
    }.getOrNull()
}
