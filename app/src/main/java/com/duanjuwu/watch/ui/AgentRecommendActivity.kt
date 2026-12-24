// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.duanjuwu.watch.R
import com.duanjuwu.watch.HongguoWatchApp
import com.duanjuwu.watch.data.SwipeFeedLoader
import com.duanjuwu.watch.data.agent.DEFAULT_RELAY_URL
import com.duanjuwu.watch.data.agent.AgentTaste
import com.duanjuwu.watch.data.agent.AgentTasteClient
import com.duanjuwu.watch.data.agent.AgentTastePresets
import com.duanjuwu.watch.data.agent.AgentTasteSettings
import com.duanjuwu.watch.data.agent.PresetBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Agent 智能推荐设置页：
 * - 内置通道：Key 由服务端统一提供，App 不显示也不能改，模型固定免费档，开箱即用；
 * - 自带 Key 方案：**每个方案单独保存自己的 Key/地址/模型**，切换新方案要求填新 Key，
 *   切回已保存过的方案自动恢复对应 Key；
 * - 画像：AI 生成草稿文本 → 用户审核/修改 → 提交后 Agent 严格依据文本分析推荐；
 * - 最近推荐：展示 Agent 最近推荐的 10 部剧，便于核验运行状态。
 */
class AgentRecommendActivity : WatchDisplayActivity() {
    /**
     * 跟进全局通透玻璃风格：整块分组卡片（SettingsGroup）挂玻璃，
     * 控件不各自成小块玻璃，前景随风格灰化，与设置页一致。
     */
    override val glassAccentBlocks: Boolean = false
    override val glassMarkedBlocksOnly: Boolean = true

    /**
     * 3 块 SettingsGroup 大玻璃由基类挂好，但本页的黄色实心按钮与深色实心输入框
     * （bg_agent_input）不在 tag_glass_block 标记内，会被 applyGlassToMarkedBlocks
     * 还原成原生实心，导致「通透没有全覆盖」。这里按全局风格给它们补挂通透玻璃：
     * 按钮用内嵌态（常态透明融入大玻璃，仅按压显形，不碎成小块玻璃），
     * 输入框用通透玻璃底（保留可编辑边界但透出背景）；原生风格下自动还原。
     */
    override fun onGlassApplied() {
        listOf(R.id.verifyButton, R.id.testButton, R.id.saveButton, R.id.clearCacheButton)
            .forEach { id ->
                (findViewById<View>(id) as? Button)?.applyGlassAccentBlock(10f, embedded = true)
            }
        listOf(
            R.id.profileDraftInput, R.id.relayUrlInput, R.id.baseUrlInput,
            R.id.apiKeyInput, R.id.modelInput,
        ).forEach { id ->
            (findViewById<View>(id) as? EditText)?.applyGlassAccentBlock(8f)
        }
    }

    private val store get() = (application as HongguoWatchApp).container.agentTasteStore
    private val client = AgentTasteClient()

    private lateinit var enableSwitch: SwitchCompat
    private lateinit var presetGroup: RadioGroup
    private lateinit var presetNote: TextView
    private lateinit var keyLink: TextView
    private lateinit var relayBlock: View
    private lateinit var relayUrlInput: EditText
    private lateinit var customBlock: View
    private lateinit var baseUrlInput: EditText
    private lateinit var apiKeyInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var channelModelBlock: View
    private lateinit var channelModelGroup: RadioGroup
    private lateinit var testResult: TextView
    private lateinit var profileSummary: TextView
    private lateinit var runStatusText: TextView
    private lateinit var profileDraftInput: EditText
    private lateinit var verifyResult: TextView
    private lateinit var recentRecsText: TextView

    private var selectedPresetId = ""
    private var keyUrl = ""
    /** 防止 selectPreset → check → 监听器 → applyPreset 递归 */
    private var suppressPresetListener = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_agent_recommend)
        WatchUi.applySafePadding(findViewById(R.id.agentRoot))

        enableSwitch = findViewById(R.id.agentEnableSwitch)
        presetGroup = findViewById(R.id.presetGroup)
        presetNote = findViewById(R.id.presetNote)
        keyLink = findViewById(R.id.keyLink)
        relayBlock = findViewById(R.id.relayBlock)
        relayUrlInput = findViewById(R.id.relayUrlInput)
        customBlock = findViewById(R.id.customBlock)
        baseUrlInput = findViewById(R.id.baseUrlInput)
        apiKeyInput = findViewById(R.id.apiKeyInput)
        modelInput = findViewById(R.id.modelInput)
        channelModelBlock = findViewById(R.id.channelModelBlock)
        channelModelGroup = findViewById(R.id.channelModelGroup)
        testResult = findViewById(R.id.testResult)
        profileSummary = findViewById(R.id.profileSummary)
        runStatusText = findViewById(R.id.runStatusText)
        profileDraftInput = findViewById(R.id.profileDraftInput)
        verifyResult = findViewById(R.id.verifyResult)
        recentRecsText = findViewById(R.id.recentRecsText)
        val testButton = findViewById<Button>(R.id.testButton)
        val verifyButton = findViewById<Button>(R.id.verifyButton)
        val saveButton = findViewById<Button>(R.id.saveButton)
        val clearCacheButton = findViewById<Button>(R.id.clearCacheButton)

        buildPresets()
        val s = store.settings()
        enableSwitch.isChecked = s.enabled
        baseUrlInput.setText(s.baseUrl)
        apiKeyInput.setText(s.apiKey)
        modelInput.setText(s.model)
        relayUrlInput.setText(s.relayUrl)
        selectedPresetId = s.presetId
        selectPreset(s.presetId)
        val savedPreference = store.profile().preferenceText
        if (savedPreference.isNotBlank()) profileDraftInput.setText(savedPreference)
        refreshProfileSummary()

        presetGroup.setOnCheckedChangeListener { _, checkedId ->
            if (suppressPresetListener) return@setOnCheckedChangeListener
            val preset = AgentTastePresets.all.firstOrNull { it.id == presetOptions[checkedId] }
            if (preset != null) applyPreset(preset.id, switchAndRestore = true)
        }
        // 手动改地址/模型 = 切到自定义（或匹配到其它方案），但不清掉正在输入的 Key
        baseUrlInput.doAfterTextChanged { onCustomEdited() }
        modelInput.doAfterTextChanged { onCustomEdited() }

        keyLink.setOnClickListener {
            if (keyUrl.isBlank()) return@setOnClickListener
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(keyUrl)))
            }.onFailure { Toast.makeText(this, "无法打开浏览器", Toast.LENGTH_SHORT).show() }
        }

        testButton.setOnClickListener {
            persistCurrentBinding()
            val current = currentSettings()
            testButton.isEnabled = false
            testResult.visibility = TextView.VISIBLE
            testResult.text = "正在测试连接…"
            lifecycleScope.launch {
                val msg = withContext(Dispatchers.IO) { client.testConnection(current) }
                testResult.text = msg
                testResult.setTextColor(
                    if (msg.startsWith("✓")) 0xFF69F0AE.toInt() else 0xFFFFB74D.toInt()
                )
                testButton.isEnabled = true
            }
        }

        saveButton.setOnClickListener {
            persistCurrentBinding()
            store.save(currentSettings())
            Toast.makeText(this, R.string.display_apply, Toast.LENGTH_SHORT).show()
            finish()
        }

        // 用户输入偏好 → Agent 深度分析 → 依据偏好打分并按 3:1 混合推荐
        verifyButton.setOnClickListener {
            if (enableSwitch.isChecked) store.save(currentSettings())
            persistCurrentBinding()
            val text = profileDraftInput.text?.toString().orEmpty()
            if (text.isBlank()) {
                verifyResult.visibility = TextView.VISIBLE
                verifyResult.text = "✗ 请先输入你的偏好：想看什么题材/设定/爽点，不想看什么"
                verifyResult.setTextColor(0xFFFFB74D.toInt())
                return@setOnClickListener
            }
            verifyButton.isEnabled = false
            verifyResult.visibility = TextView.VISIBLE
            verifyResult.text = "正在让 Agent 深度分析你的偏好并给候选剧打分…"
            lifecycleScope.launch {
                val msg = withContext(Dispatchers.IO) { analyzePreferenceFlow(text) }
                verifyResult.text = msg
                verifyResult.setTextColor(
                    if (msg.startsWith("✓")) 0xFF69F0AE.toInt() else 0xFFFFB74D.toInt()
                )
                refreshProfileSummary()
                verifyButton.isEnabled = true
            }
        }

        clearCacheButton.setOnClickListener {
            store.clearCache()
            profileDraftInput.setText("")
            refreshProfileSummary()
            Toast.makeText(this, R.string.agent_clear_cache_done, Toast.LENGTH_SHORT).show()
        }
    }

    /** 把用户输入的偏好交给 Agent 深度分析，并立即据此给候选剧打分推荐。 */
    private suspend fun analyzePreferenceFlow(text: String): String {
        val container = (application as HongguoWatchApp).container
        if (!store.settings().enabled) return "✗ 请先打开上方「启用 Agent 剧情推荐」开关并保存"
        if (!container.agentTaste.isActive()) return "✗ 配置未生效，请先点「测试连接」确认通道可用"
        return runCatching {
            val first = SwipeFeedLoader.firstPage(container.repository, personalized = false)
            container.agentTaste.analyzePreference(text, first.cards)
        }.getOrElse { "✗ 分析失败：${it.message?.take(60).orEmpty()}" }
    }

    override fun onResume() {
        super.onResume()
        refreshProfileSummary()
    }

    private fun refreshProfileSummary() {
        val profile = store.profile()
        if (profile.summary.isNotBlank() || profile.likes.isNotEmpty() || profile.dislikes.isNotEmpty()) {
            val state = if (profile.confirmed) "已审核生效" else "草稿·待审核提交"
            profileSummary.text = buildString {
                append("AI 画像【$state】")
                if (profile.summary.isNotBlank()) append("：${profile.summary}")
                if (profile.likes.isNotEmpty()) append("\n偏爱：${profile.likes.take(4).joinToString("、")}")
                if (profile.dislikes.isNotEmpty()) append("\n雷区：${profile.dislikes.take(3).joinToString("、")}")
            }
        } else {
            profileSummary.text = "尚未分析偏好：在下方输入你想看/不想看的偏好，再点「AI 深度分析偏好并开始推荐」"
        }
        // 回填用户偏好（只在输入框为空时填，避免覆盖用户正在编辑的内容）
        val draft = profile.preferenceText.ifBlank { profile.draftText }
        if (draft.isNotBlank() && profileDraftInput.text?.toString().orEmpty().isBlank()) {
            profileDraftInput.setText(draft)
        }
        val st = store.runStatus()
        val active = (application as HongguoWatchApp).container.agentTaste.isActive()
        runStatusText.text = buildString {
            append("开关：").append(if (active) "已生效" else "未生效")
            append(" · 通道：").append(AgentTastePresets.byId(store.settings().presetId)?.label ?: "自定义")
            append("\n后台运行 ").append(st.runCount).append(" 次 · 已打分 ")
            append(st.scoredCount).append(" 部剧")
            if (st.profileAt > 0L) {
                append(" · 画像更新于 ").append(
                    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(st.profileAt))
                )
            }
            if (st.lastError.isNotBlank()) append("\n最近一次失败：").append(st.lastError)
        }
        refreshRecentRecs()
    }

    private fun refreshRecentRecs() {
        val items = store.recentRecommendations()
        recentRecsText.text = if (items.isEmpty()) {
            "暂无推荐记录：输入偏好并让 AI 深度分析后，Agent 会给候选剧打分并把最推荐的 10 部列在这里。"
        } else {
            val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            items.mapIndexed { index, item ->
                val score = (if (item.boost > 0) "+" else "") + String.format(java.util.Locale.US, "%.1f", item.boost)
                val reason = if (item.reason.isNotBlank()) " · ${item.reason}" else ""
                "${index + 1}. 《${item.title.ifBlank { "未知剧名" }}》 $score$reason" +
                    (if (item.at > 0L) "（${fmt.format(java.util.Date(item.at))}）" else "")
            }.joinToString("\n")
        }
    }

    private val presetOptions = HashMap<Int, String>()

    private fun buildPresets() {
        AgentTastePresets.all.forEachIndexed { index, preset ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = preset.label
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                layoutParams = RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = if (index == 0) 0 else 12 }
            }
            presetOptions[rb.id] = preset.id
            presetGroup.addView(rb)
        }
    }

    private fun selectPreset(id: String) {
        suppressPresetListener = true
        val radioId = presetOptions.entries.firstOrNull { it.value == id }?.key
        if (radioId != null) presetGroup.check(radioId) else presetGroup.clearCheck()
        suppressPresetListener = false
        val preset = AgentTastePresets.byId(id)
        presetNote.text = preset?.note.orEmpty()
        keyUrl = preset?.keyUrl.orEmpty()
        keyLink.visibility = if (keyUrl.isBlank()) View.GONE else View.VISIBLE
        keyLink.text = if (keyUrl.isBlank()) {
            getString(R.string.agent_key_link)
        } else {
            "点此打开「${preset?.label?.substringBefore("（") ?: "平台"}」免费 Key 领取页"
        }
        val builtIn = preset?.builtInChannel == true
        // 内置通道：地址与 Key 都不显示、不可修改，装好即用
        relayBlock.visibility = View.GONE
        customBlock.visibility = if (builtIn) View.GONE else View.VISIBLE
        channelModelBlock.visibility = if (builtIn) View.VISIBLE else View.GONE
        if (builtIn) buildChannelModels(preset?.channelModels.orEmpty())
    }

    private fun buildChannelModels(models: List<String>) {
        channelModelGroup.removeAllViews()
        models.forEachIndexed { index, model ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = model
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                isChecked = index == 0
                layoutParams = RadioGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            channelModelGroup.addView(rb)
        }
    }

    /**
     * 切换方案：先把当前方案的输入存进它的绑定，再恢复目标方案的绑定。
     * - 目标方案存过 Key：自动填回该 Key（并提示已恢复）；
     * - 目标方案没存过 Key：清空 Key 并提示需要填新 Key。
     */
    private fun applyPreset(id: String, switchAndRestore: Boolean) {
        if (switchAndRestore && selectedPresetId.isNotBlank() && selectedPresetId != id) {
            persistCurrentBinding()
        }
        selectedPresetId = id
        selectPreset(id)
        val preset = AgentTastePresets.byId(id) ?: return
        if (preset.builtInChannel || !switchAndRestore) return
        val binding = store.bindingFor(id)
        baseUrlInput.setText(binding?.baseUrl?.takeIf { it.isNotBlank() } ?: preset.baseUrl)
        modelInput.setText(binding?.model?.takeIf { it.isNotBlank() } ?: preset.model)
        apiKeyInput.setText(binding?.apiKey.orEmpty())
        if (binding?.hasKey == true) {
            presetNote.text = "${preset.note}\n\n✓ 已自动恢复该方案保存的 Key"
        } else {
            presetNote.text = "${preset.note}\n\n⚠ 该方案还没有保存 Key：请粘贴 ${preset.label.substringBefore("（")} 的 Key，保存后会与这个方案绑定"
        }
    }

    /** 把当前选中的非内置方案（地址 / Key / 模型）保存到它自己的绑定里。 */
    private fun persistCurrentBinding() {
        val preset = AgentTastePresets.byId(selectedPresetId) ?: return
        if (preset.builtInChannel) return
        val key = apiKeyInput.text?.toString().orEmpty().trim()
        val base = baseUrlInput.text?.toString().orEmpty()
        val model = modelInput.text?.toString().orEmpty()
        // 没填 Key 就不覆盖，避免误清已保存的绑定
        if (key.isBlank() && base.isBlank() && model.isBlank()) return
        store.saveBinding(
            selectedPresetId,
            PresetBinding(
                baseUrl = AgentTasteClient.normalizeBaseUrl(base),
                apiKey = key,
                model = model.trim(),
            ),
        )
    }

    private fun onCustomEdited() {
        if (suppressPresetListener) return
        val selected = AgentTastePresets.byId(selectedPresetId)
        // 内置通道不显示输入框；「使用自己的 API」本就自由填写，保持选中不清零
        if (selected?.builtInChannel == true || selected?.isCustom == true) return
        val text = baseUrlInput.text?.toString().orEmpty().trim()
        val matched = AgentTastePresets.all.firstOrNull {
            !it.builtInChannel && it.baseUrl.isNotBlank() &&
                AgentTasteClient.normalizeBaseUrl(it.baseUrl) == AgentTasteClient.normalizeBaseUrl(text)
        }
        if (matched == null) {
            selectedPresetId = ""
            suppressPresetListener = true
            presetGroup.clearCheck()
            suppressPresetListener = false
            presetNote.text = "自定义接口：任何 OpenAI 兼容 /chat/completions 都可用"
            keyUrl = ""
            keyLink.visibility = View.GONE
        } else {
            applyPreset(matched.id, switchAndRestore = false)
        }
    }

    private fun currentSettings(): AgentTasteSettings {
        val preset = AgentTastePresets.byId(selectedPresetId)
        val builtIn = preset?.builtInChannel == true
        return AgentTasteSettings(
            enabled = enableSwitch.isChecked,
            presetId = selectedPresetId,
            baseUrl = baseUrlInput.text?.toString().orEmpty(),
            apiKey = if (builtIn) "" else apiKeyInput.text?.toString().orEmpty(),
            model = if (builtIn) {
                preset?.channelModels?.firstOrNull().orEmpty()
            } else {
                modelInput.text?.toString().orEmpty().ifBlank {
                    AgentTastePresets.byId(selectedPresetId)?.model ?: "agnes-3.0-flash"
                }
            },
            relayUrl = if (builtIn) DEFAULT_RELAY_URL else relayUrlInput.text?.toString().orEmpty(),
        )
    }
}
