// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.R
import com.duanjuwu.watch.databinding.ActivityPersonalizationBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 个性化外观设置：选照片替代纯黑背景，前景文字转玻璃质感描边字。
 * 图片即时压缩进应用私有目录；开关与设置页共用同一套 DataStore。
 */
class PersonalizationActivity : WatchDisplayActivity() {
    override val useCustomDisplaySize: Boolean = false
    private lateinit var binding: ActivityPersonalizationBinding
    private val settings get() = (application as HongguoWatchApp).container.settings

    private var hasPhoto = false
    private var glassFg = true
    private var liveGlass = true

    private val pickLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importPhoto(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPersonalizationBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
        WatchUi.applySafePadding(binding.personalRoot, topChrome = binding.personalToolbar, bottomChrome = binding.saveButton)
        WatchToolbarClock(this, binding.toolbarClock)

        onBackPressedDispatcher.addCallback(this) { saveAndFinish() }
        binding.backButton.setOnClickListener { saveAndFinish() }
        binding.saveButton.setOnClickListener { saveAndFinish() }
        binding.pickButton.setOnClickListener { pickLauncher.launch(arrayOf("image/*")) }
        binding.clearButton.setOnClickListener { clearPhoto() }

        binding.glassFgSwitch.setOnCheckedChangeListener { _, checked ->
            glassFg = checked
            refreshPreview()
        }
        binding.liveGlassSwitch.setOnCheckedChangeListener { _, checked ->
            liveGlass = checked
        }

        lifecycleScope.launch {
            hasPhoto = settings.personalBgPath.first().isNotBlank()
            glassFg = settings.personalGlassForeground.first()
            liveGlass = settings.personalLiveGlass.first()
            binding.glassFgSwitch.isChecked = glassFg
            binding.liveGlassSwitch.isChecked = liveGlass
            refreshStatus()
            refreshPreview()
        }
    }

    private fun refreshStatus() {
        binding.bgStatus.text = getString(
            if (hasPhoto) R.string.settings_personalization_on else R.string.settings_personalization_none,
        )
    }

    private fun refreshPreview() {
        val bitmap = PersonalBackground.decode(this)
        if (bitmap != null) {
            val drawable = BitmapDrawable(resources, bitmap)
            drawable.gravity = android.view.Gravity.CENTER
            binding.previewArea.background = drawable
        }
        PersonalBackgroundLayer.applyForegroundWhenReady(
            this,
            enabled = bitmap != null && glassFg,
            strength = 1f,
        )
    }

    private fun importPhoto(uri: Uri) {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { PersonalBackground.import(this@PersonalizationActivity, uri) }
            if (file == null) {
                Toast.makeText(this@PersonalizationActivity, R.string.personalization_pick_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            settings.setPersonalBgPath(file.absolutePath)
            hasPhoto = true
            refreshStatus()
            refreshPreview()
            Toast.makeText(this@PersonalizationActivity, R.string.personalization_picked, Toast.LENGTH_SHORT).show()
        }
    }

    private fun clearPhoto() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { PersonalBackground.clear(this@PersonalizationActivity) }
            settings.setPersonalBgPath("")
            hasPhoto = false
            refreshStatus()
            binding.previewArea.background = androidx.core.content.ContextCompat.getDrawable(this@PersonalizationActivity, R.drawable.bg_setting_block)
            PersonalBackgroundLayer.install(this@PersonalizationActivity, null)
            PersonalBackgroundLayer.applyForegroundWhenReady(this@PersonalizationActivity, enabled = false, strength = 1f)
            Toast.makeText(this@PersonalizationActivity, R.string.personalization_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveAndFinish() {
        lifecycleScope.launch {
            settings.setPersonalGlassForeground(glassFg)
            settings.setPersonalLiveGlass(liveGlass)
            finish()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && WatchUi.isCompactWatch(this)) WatchUi.applyImmersive(this)
    }
}
