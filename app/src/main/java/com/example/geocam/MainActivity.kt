package com.example.geocam

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.view.OrientationEventListener
import android.view.Surface
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var coordsText: TextView
    private lateinit var shutter: View
    private lateinit var fused: FusedLocationProviderClient
    private lateinit var cameraExecutor: ExecutorService

    private var imageCapture: ImageCapture? = null
    private var lastLocation: Location? = null
    private var locationStarted = false

    private val permissions = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            startWhatIsAllowed()
        }

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let {
                lastLocation = it
                showLocation(it)
            }
        }
    }

    // Поворачиваем снимок вместе с телефоном, хотя сам экран зафиксирован в портрете
    private val orientationListener by lazy {
        object : OrientationEventListener(this) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                imageCapture?.targetRotation = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        previewView = findViewById(R.id.previewView)
        coordsText = findViewById(R.id.coordsText)
        shutter = findViewById(R.id.shutter)
        fused = LocationServices.getFusedLocationProviderClient(this)
        cameraExecutor = Executors.newSingleThreadExecutor()

        shutter.setOnClickListener { takePhoto() }

        val missing = permissions.filter { !granted(it) }
        if (missing.isEmpty()) startWhatIsAllowed() else permissionLauncher.launch(missing.toTypedArray())
    }

    override fun onStart() {
        super.onStart()
        orientationListener.enable()
    }

    override fun onStop() {
        orientationListener.disable()
        super.onStop()
    }

    override fun onDestroy() {
        fused.removeLocationUpdates(locationCallback)
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun hasLocationPermission() =
        granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun startWhatIsAllowed() {
        if (granted(Manifest.permission.CAMERA)) {
            startCamera()
        } else {
            Toast.makeText(this, "Нужен доступ к камере", Toast.LENGTH_LONG).show()
        }
        if (hasLocationPermission()) {
            startLocation()
        } else {
            coordsText.text = "Нет доступа к геопозиции"
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (locationStarted) return
        locationStarted = true
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(1000L)
            .build()
        fused.requestLocationUpdates(request, locationCallback, mainLooper)
    }

    private fun showLocation(location: Location) {
        val accuracy = if (location.hasAccuracy()) "  ±${location.accuracy.toInt()} м" else ""
        coordsText.text = String.format(Locale.US, "%.6f, %.6f", location.latitude, location.longitude) + accuracy
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        // Фиксируем координаты в момент нажатия
        val location = lastLocation
        val time = System.currentTimeMillis()
        if (location == null) {
            Toast.makeText(this, "Координаты ещё не определены", Toast.LENGTH_SHORT).show()
        }

        shutter.isEnabled = false
        val raw = File(cacheDir, "raw_$time.jpg")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(raw).build(),
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    try {
                        val stamped = Stamper.stamp(raw, location, time)
                        runOnUiThread {
                            shutter.isEnabled = true
                            startActivity(
                                Intent(this@MainActivity, EditorActivity::class.java)
                                    .putExtra(EditorActivity.EXTRA_PATH, stamped.absolutePath)
                            )
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            shutter.isEnabled = true
                            Toast.makeText(this@MainActivity, "Ошибка: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    runOnUiThread {
                        shutter.isEnabled = true
                        Toast.makeText(this@MainActivity, "Не удалось снять: ${exception.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        )
    }
}
