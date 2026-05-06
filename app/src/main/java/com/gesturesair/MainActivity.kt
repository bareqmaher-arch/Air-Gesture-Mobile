package com.gesturesair

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gesturesair.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    companion object {
        private const val REQ_CAMERA  = 100
        private const val REQ_OVERLAY = 101
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.btnOpenAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        b.btnStart.setOnClickListener { checkPermissionsAndStart() }
        b.btnStop.setOnClickListener  { stopService(Intent(this, FloatingOverlayService::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        refreshStatusUI()
    }

    private fun refreshStatusUI() {
        val cam    = hasCameraPermission()
        val overlay = Settings.canDrawOverlays(this)
        val acc    = GestureAccessibilityService.instance != null

        b.statusCamera.text       = if (cam)     "✅  Camera permission"       else "❌  Camera permission"
        b.statusOverlay.text      = if (overlay) "✅  Overlay permission"      else "❌  Overlay permission"
        b.statusAccessibility.text = if (acc)   "✅  Accessibility enabled"   else "❌  Accessibility (tap button below)"

        b.btnStart.isEnabled = cam && overlay && acc
        b.btnStart.alpha     = if (b.btnStart.isEnabled) 1f else 0.45f
    }

    private fun checkPermissionsAndStart() {
        when {
            !hasCameraPermission() -> {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.CAMERA), REQ_CAMERA
                )
            }
            !Settings.canDrawOverlays(this) -> {
                startActivityForResult(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    ), REQ_OVERLAY
                )
            }
            GestureAccessibilityService.instance == null -> {
                Toast.makeText(
                    this,
                    "Please enable \"Gestures Air\" in Accessibility → Installed apps",
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            else -> {
                ContextCompat.startForegroundService(
                    this, Intent(this, FloatingOverlayService::class.java)
                )
                Toast.makeText(this, "Gestures Air started!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) checkPermissionsAndStart()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_OVERLAY) checkPermissionsAndStart()
    }
}
