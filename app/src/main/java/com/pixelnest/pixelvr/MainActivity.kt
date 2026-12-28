package com.pixelnest.pixelvr

import android.app.Activity
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import kotlin.math.abs

/**
 * PixelVR Phase 1 only: stereo 3D room + head tracking + recenter.
 * No panels, no hands, no browser, no camera in this phase.
 */
class MainActivity : Activity(), SensorEventListener {

    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: VrRenderer
    private var sensorManager: SensorManager? = null
    private var rotationSensor: Sensor? = null
    private var accelSensor: Sensor? = null
    private var magSensor: Sensor? = null
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var haveAccel = false
    private var haveMag = false

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var dragged = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()

        renderer = VrRenderer()
        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        setContentView(glView)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        if (rotationSensor == null) {
            accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            magSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        }
        val msg = if (rotationSensor != null || (accelSensor != null && magSensor != null))
            "PixelVR Phase 1 — Tap = Recenter · Long press = distortion on/off"
        else
            "PixelVR Phase 1 — No rotation sensor: drag to look · Tap = Recenter"
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun hideSystemUi() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    override fun onResume() {
        super.onResume()
        hideSystemUi()
        glView.onResume()
        val sm = sensorManager ?: return
        rotationSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        accelSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        magSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onPause() {
        sensorManager?.unregisterListener(this)
        glView.onPause()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                val q = FloatArray(4)
                SensorManager.getQuaternionFromVector(q, event.values)
                renderer.setHeadQuaternion(q)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                System.arraycopy(event.values, 0, accelValues, 0, 3); haveAccel = true
                updateFallbackOrientation()
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                System.arraycopy(event.values, 0, magValues, 0, 3); haveMag = true
                updateFallbackOrientation()
            }
        }
    }

    private fun updateFallbackOrientation() {
        if (!haveAccel || !haveMag) return
        val r = FloatArray(9)
        if (SensorManager.getRotationMatrix(r, null, accelValues, magValues)) {
            renderer.setHeadRotationMatrix(r)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x; downY = event.y
                downTime = System.currentTimeMillis(); dragged = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                if (abs(dx) > 24f || abs(dy) > 24f) dragged = true
                if (dragged) {
                    // Drag look: useful on a table / no-gyro phone. Small, smooth steps.
                    renderer.addManualLook(dx * 0.00012f, dy * 0.00012f)
                }
            }
            MotionEvent.ACTION_UP -> {
                val dt = System.currentTimeMillis() - downTime
                if (!dragged) {
                    if (dt > 600) {
                        val on = renderer.toggleDistortion()
                        Toast.makeText(this, if (on) "Lens distortion ON" else "Lens distortion OFF",
                            Toast.LENGTH_SHORT).show()
                    } else {
                        renderer.recenter()
                        Toast.makeText(this, "Recenter", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        return true
    }
}
