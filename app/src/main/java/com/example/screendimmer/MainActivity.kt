package com.example.screendimmer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var dimSwitch: SwitchCompat
    private lateinit var levelLabel: TextView
    private lateinit var levelSeek: SeekBar
    private lateinit var permissionStatus: TextView
    private var updatingSwitch = false

    // Fires when the user comes back from the "Display over other apps" settings screen
    private val overlaySettings =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (Settings.canDrawOverlays(this)) startDimmer()
            refreshPermissionText()
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dimSwitch = findViewById(R.id.dimSwitch)
        levelLabel = findViewById(R.id.levelLabel)
        levelSeek = findViewById(R.id.levelSeek)
        permissionStatus = findViewById(R.id.permissionStatus)

        val saved = DimmerService.savedLevel(this)
        levelSeek.progress = saved
        levelLabel.text = getString(R.string.dim_level, saved)

        levelSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                levelLabel.text = getString(R.string.dim_level, progress)
                if (!fromUser) return
                DimmerService.saveLevel(this@MainActivity, progress)
                if (DimmerService.isRunning) {
                    startService(
                        Intent(this@MainActivity, DimmerService::class.java)
                            .setAction(DimmerService.ACTION_UPDATE)
                            .putExtra(DimmerService.EXTRA_LEVEL, progress)
                    )
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })

        dimSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingSwitch) return@setOnCheckedChangeListener
            if (checked) onTurnOn() else stopDimmer()
        }
    }

    override fun onResume() {
        super.onResume()
        setSwitch(DimmerService.isRunning)
        refreshPermissionText()
    }

    private fun onTurnOn() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (Settings.canDrawOverlays(this)) {
            startDimmer()
        } else {
            // Special permission: the user has to grant it on a settings screen
            setSwitch(false)
            overlaySettings.launch(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }

    private fun startDimmer() {
        val intent = Intent(this, DimmerService::class.java)
            .setAction(DimmerService.ACTION_START)
            .putExtra(DimmerService.EXTRA_LEVEL, levelSeek.progress)
        ContextCompat.startForegroundService(this, intent)
        DimmerService.isRunning = true // the service resets this if it can't start
        setSwitch(true)
    }

    private fun stopDimmer() {
        stopService(Intent(this, DimmerService::class.java))
        DimmerService.isRunning = false
    }

    private fun setSwitch(on: Boolean) {
        updatingSwitch = true
        dimSwitch.isChecked = on
        updatingSwitch = false
    }

    private fun refreshPermissionText() {
        permissionStatus.setText(
            if (Settings.canDrawOverlays(this)) R.string.perm_ok else R.string.perm_missing
        )
    }
}
