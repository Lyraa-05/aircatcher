package ie.setu.aircatcher

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.asin
import kotlin.math.atan2

data class Pointing(
    val azimuthTrue: Double,   // degrees clockwise from TRUE north
    val elevation: Double,     // degrees above horizon
    val lowAccuracy: Boolean,
)

/**
 * Camera pointing direction from TYPE_ROTATION_VECTOR.
 *
 * getRotationMatrixFromVector gives R mapping device coords to world coords where
 * world X = east, Y = magnetic north, Z = up. The back camera looks along device -Z,
 * so its world direction is R * (0, 0, -1) = (-R[2], -R[5], -R[8]).
 * This works in any phone pose, no remapCoordinateSystem needed.
 *
 * Magnetic -> true north: add GeomagneticField declination (east positive).
 */
class OrientationTracker(context: Context, private val onUpdate: (Pointing) -> Unit) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val r = FloatArray(9)
    private var accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH

    /** Set from the latest location fix. */
    var declination = 0.0

    fun setLocation(lat: Double, lon: Double, altM: Double) {
        declination = GeomagneticField(lat.toFloat(), lon.toFloat(), altM.toFloat(), System.currentTimeMillis())
            .declination.toDouble()
    }

    fun start() = sensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(r, event.values)
        val e = -r[2].toDouble()
        val n = -r[5].toDouble()
        val u = -r[8].toDouble()
        val azMag = Math.toDegrees(atan2(e, n))
        val el = Math.toDegrees(asin(u.coerceIn(-1.0, 1.0)))
        val azTrue = ((azMag + declination) % 360 + 360) % 360
        onUpdate(Pointing(azTrue, el, accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW))
    }

    override fun onAccuracyChanged(s: Sensor?, acc: Int) {
        accuracy = acc
    }
}
