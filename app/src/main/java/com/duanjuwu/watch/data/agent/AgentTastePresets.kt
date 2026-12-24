// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data.agent

/**
 * 内置免费 / 低价 OpenAI 兼容接口预设。
 *
 * 用户只需在对应平台注册领取一个免费 Key，点一下预设即自动填好
 * 地址与模型名，不必自己查文档。所有「免费」均指平台当前政策，可能随时调整，
 * 以官方定价页为准；App 不内置任何 Key、不做转发。
 *
 * 安全说明：任何第三方 API 的 Key 都不能硬编码进客户端（反编译即泄露，
 * 且违反各平台安全条款、免费档共享 RPM 限流会被刷爆），因此这里内置的是
 * 「接口配置」而非「密钥」。
 */
data class AgentPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val model: String,
    /** 视觉模型名（可选）：用于截图找剧；为空表示该平台此预设无免费视觉模型。 */
    val visionModel: String = "",
    /** 领取 Key 的官方地址，设置页可展示给用户。 */
    val keyUrl: String,
    /** 一句话说明（免费政策、限流、速度等）。 */
    val note: String,
    /** 该模型默认带深度思考，需显式 thinking=disabled，否则可能空返回。 */
    val needsThinkingOff: Boolean = false,
    /** 该平台的 /models 接口不列免费模型，测试连接要改用一次最小 chat 请求。 */
    val modelsHidden: Boolean = false,
    /** 内置通道：Key 由用户自己的中转服务统一提供，客户端不显示、不填写。 */
    val builtInChannel: Boolean = false,
    /** 内置通道固定可选的免费模型，避免用户选到按量计费的模型。 */
    val channelModels: List<String> = emptyList(),
    /** 自定义 API：展示地址/Key/模型输入框，不自动覆盖用户已填内容。 */
    val isCustom: Boolean = false,
) {
    val isFree: Boolean get() = FREE_IDS.contains(id)

    companion object {
        private val FREE_IDS = setOf(
            "agnes_relay", "agnes_cn", "agnes_intl",
            "zhipu_flash", "zhipu_flash47", "zhipu_vision", "zhipu_46v",
            "tencent_hunyuan", "openrouter", "siliconflow", "modelscope",
        )
    }
}

object AgentTastePresets {

    /** 展示顺序：开箱即用的内置通道排最前，其后按稳定性排列。 */
    val all: List<AgentPreset> = listOf(
        AgentPreset(
            id = "agnes_relay",
            label = "Agnes 内置通道（开箱即用·推荐）",
            baseUrl = "",
            model = "agnes-3.0-flash",
            visionModel = "agnes-3.0-flash",
            keyUrl = "",
            note = "内置通道，开箱即用：地址与 Key 都由应用统一提供，不显示也不能修改，只管打开开关即可。模型固定为免费档 agnes-3.0-flash，不会选到计费模型。",
            modelsHidden = true,
            builtInChannel = true,
            channelModels = listOf("agnes-3.0-flash"),
        ),
        AgentPreset(
            id = "agnes_cn",
            label = "Agnes 3.0 Flash（国内站·免费首选）",
            baseUrl = "https://api.agnes-ai.cn/v1",
            model = "agnes-3.0-flash",
            visionModel = "agnes-3.0-flash",
            keyUrl = "https://platform.agnes-ai.cn/",
            note = "国内直连低延迟、不限额度免费（仅每分钟请求数限流）；邮箱/谷歌/GitHub 注册免绑卡，创建 Key 后粘贴即可。国内站 Key 只能配国内站地址。",
            modelsHidden = true,
        ),
        AgentPreset(
            id = "agnes_intl",
            label = "Agnes 3.0 Flash（国际站·免费）",
            baseUrl = "https://apihub.agnes-ai.com/v1",
            model = "agnes-3.0-flash",
            visionModel = "agnes-3.0-flash",
            keyUrl = "https://platform.agnes-ai.com/",
            note = "国际站天使用户免费档，512K 上下文、支持图文输入；邮箱注册免绑卡。国际站 Key 只能配国际站地址，与国内站不通用。",
            modelsHidden = true,
        ),
        AgentPreset(
            id = "zhipu_flash",
            label = "智谱 GLM-4-Flash（免费·最稳）",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            model = "glm-4-flash",
            visionModel = "glm-4.6v-flash",
            keyUrl = "https://open.bigmodel.cn/usercenter/apikeys",
            note = "永久免费，中文好、速度快；手机号注册即可。免费视觉模型 glm-4.6v-flash（128K，支持看图）。",
        ),
        AgentPreset(
            id = "zhipu_flash47",
            label = "智谱 GLM-4.7-Flash（免费·新版）",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            model = "glm-4.7-flash",
            visionModel = "glm-4.6v-flash",
            keyUrl = "https://open.bigmodel.cn/usercenter/apikeys",
            note = "永久免费，200K 上下文；高峰期限流较明显，请求已自动关闭思考以避免空返回。",
            needsThinkingOff = true,
            modelsHidden = true,
        ),
        AgentPreset(
            id = "zhipu_46v",
            label = "智谱 GLM-4.6V-Flash（免费·视觉）",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            model = "glm-4.6v-flash",
            visionModel = "glm-4.6v-flash",
            keyUrl = "https://open.bigmodel.cn/usercenter/apikeys",
            note = "永久免费的多模态模型，128K 上下文、文本与看图都强；与智谱其它免费模型共用一个 Key。",
            needsThinkingOff = true,
            modelsHidden = true,
        ),
        AgentPreset(
            id = "tencent_hunyuan",
            label = "腾讯混元 Lite（免费·不限量）",
            baseUrl = "https://api.hunyuan.cloud.tencent.com/v1",
            model = "hunyuan-lite",
            keyUrl = "https://console.cloud.tencent.com/hunyuan/api-key",
            note = "hunyuan-lite 永久免费、不限额度；需腾讯云实名并在控制台创建 API Key。理解力偏基础，胜在稳定不限量。",
            modelsHidden = true,
        ),
        AgentPreset(
            id = "siliconflow",
            label = "硅基流动（部分模型免费）",
            baseUrl = "https://api.siliconflow.cn/v1",
            model = "Qwen/Qwen3-8B",
            keyUrl = "https://cloud.siliconflow.cn/account/ak",
            note = "一个 Key 调多家开源模型，认准价格页标「免费」的型号；免费额度以官方为准。",
        ),
        AgentPreset(
            id = "modelscope",
            label = "魔搭 ModelScope（每天约 250 次）",
            baseUrl = "https://api-inference.modelscope.cn/v1",
            model = "Qwen/Qwen3-8B",
            keyUrl = "https://modelscope.cn/my/myaccesstoken",
            note = "每日登录送魔粒，需绑定实名阿里云账号；个人零成本，不适合高并发。",
        ),
        AgentPreset(
            id = "openrouter",
            label = "OpenRouter（免费模型聚合）",
            baseUrl = "https://openrouter.ai/api/v1",
            model = "deepseek/deepseek-r1:free",
            keyUrl = "https://openrouter.ai/keys",
            note = "一个 Key 调用多家带 :free 后缀的免费模型，每天约 50 次；免费模型名单会变动，可在下方模型框改其它 :free 型号。",
            needsThinkingOff = true,
            modelsHidden = true,
        ),
        AgentPreset(
            id = "deepseek",
            label = "DeepSeek Flash（低价·送额度）",
            baseUrl = "https://api.deepseek.com",
            model = "deepseek-flash",
            keyUrl = "https://platform.deepseek.com/api_keys",
            note = "注册送额度、价格极低；支持看图（deepseek-flash），非永久免费，以账户余额为准。",
            needsThinkingOff = true,
        ),
        AgentPreset(
            id = "custom_api",
            label = "使用自己的 API（自定义接口）",
            baseUrl = "",
            model = "",
            keyUrl = "",
            note = "填写任意 OpenAI 兼容 /chat/completions 地址、自己的 Key 和模型名；支持自建中转、LocalAI、 OpenAI、阿里云百炼等。",
            isCustom = true,
            modelsHidden = true,
        ),
    )

    fun byId(id: String): AgentPreset? = all.firstOrNull { it.id == id }

    /** 按模型名推断是否应关闭 thinking（部分厂商字段名相同、默认开启会耗尽 max_tokens）。 */
    fun needsThinkingOff(model: String): Boolean {
        val m = model.lowercase()
        return m.contains("deepseek") ||
            m.contains("glm-4.5-flash") ||
            m.contains("glm-4.6v") ||
            m.contains("glm-4.7-flash") ||
            m.contains("glm-z1") ||
            m.contains("thinking")
    }
}
