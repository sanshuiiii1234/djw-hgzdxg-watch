// SPDX-License-Identifier: GPL-3.0-only
package com.duanjuwu.watch.data

/**
 * 唯一的对外联系方式。
 *
 * 短剧屋只通过 QQ 群分发更新，不上架应用商店，也不做在线更新服务器：
 * 新版安装包放在群文件里，用户下载后由「检查更新」在本地扫描识别。
 * 群号只在这里维护，界面上的所有入口都读这个常量。
 */
object AppContact {

    /** 短剧屋自己的用户群（非原作者群）。改群只改这一处。 */
    const val QQ_GROUP = "1139828358"

    /** 唤起 QQ 加群卡片；没装 QQ 时由调用方回退到复制群号。 */
    val qqGroupIntentUri: String
        get() = "mqqapi://card/show_pslcard?src_type=internal&version=1" +
            "&uin=$QQ_GROUP&card_type=group&source=qrcode"

    /**
     * GPL-3.0 §6(b) 允许「随分发提供三年有效的书面承诺、应索要提供源码」。
     * 本项目不上传代码仓库，因此以此形式履行 Corresponding Source 义务。
     *
     * 同时把分发渠道与上游区分清楚：群是短剧屋的，不是原作者的。
     */
    val SOURCE_OFFER: String
        get() = "本应用为短剧屋维护的修改版，基于 GPL-3.0 开源项目 hongguo-watch" +
            "（原作者：张の梦想）修改，遵循 GPL-3.0 并保留上游署名与许可声明。\n\n" +
            "短剧屋的更新只在短剧屋 QQ 群 $QQ_GROUP 发布，该群与原作者及上游项目无关，" +
            "请勿向上游作者索要本版本或反馈本版本的问题。\n\n" +
            "完整对应源码可向群主索取，自本次分发起三年内有效。"
}
