#!/usr/bin/env python3
"""把 bvc2 解码支持（源自 librempeg / wxyzh/ffmpeg-bvc2 的 107 行 patch）
适配到 ShikinChen/FFmpeg ff7.1--ijk0.8.8 分支。每处替换都带断言。"""
import sys
from pathlib import Path

ROOT = Path(sys.argv[1])
assert (ROOT / "libavcodec").is_dir(), ROOT


def sub(rel, old, new, count=1):
    p = ROOT / rel
    s = p.read_text(encoding="utf-8")
    n = s.count(old)
    assert n == count, f"{rel}: expected {count} occurrence(s), found {n}\n---\n{old[:200]}"
    p.write_text(s.replace(old, new, count), encoding="utf-8")
    print("OK", rel)


# 1. configure
sub("configure", "    cbs_av1\n    cbs_h264\n", "    cbs_av1\n    cbs_bvc2\n    cbs_h264\n")
sub("configure", 'cbs_av1_select="cbs"\ncbs_h264_select="cbs"\n',
    'cbs_av1_select="cbs"\ncbs_bvc2_select="cbs"\ncbs_h264_select="cbs"\n')
sub("configure", 'vvc_decoder_select="cabac cbs_h266 golomb videodsp"\n',
    'vvc_decoder_select="cabac cbs_h266 golomb videodsp"\n'
    'bvc2_decoder_select="cabac cbs_bvc2 golomb videodsp"\n')

# 2. libavcodec/Makefile
sub("libavcodec/Makefile",
    "OBJS-$(CONFIG_CBS_AV1)                 += cbs_av1.o\n",
    "OBJS-$(CONFIG_CBS_AV1)                 += cbs_av1.o\n"
    "OBJS-$(CONFIG_CBS_BVC2)                += cbs_h2645.o cbs_sei.o h2645_parse.o\n")
sub("libavcodec/Makefile",
    "OBJS-$(CONFIG_BMV_VIDEO_DECODER)       += bmvvideo.o\n",
    "OBJS-$(CONFIG_BMV_VIDEO_DECODER)       += bmvvideo.o\n"
    "OBJS-$(CONFIG_BVC2_DECODER)            += h2645data.o\n")

# 3. libavcodec/allcodecs.c
sub("libavcodec/allcodecs.c",
    "extern const FFCodec ff_brender_pix_decoder;\n",
    "extern const FFCodec ff_brender_pix_decoder;\nextern const FFCodec ff_bvc2_decoder;\n")

# 4. libavcodec/cbs.c
sub("libavcodec/cbs.c",
    "#if CONFIG_CBS_AV1\n    &ff_cbs_type_av1,\n#endif\n",
    "#if CONFIG_CBS_AV1\n    &ff_cbs_type_av1,\n#endif\n"
    "#if CONFIG_CBS_BVC2\n    &ff_cbs_type_bvc2,\n#endif\n")
sub("libavcodec/cbs.c",
    "#if CONFIG_CBS_AV1\n    AV_CODEC_ID_AV1,\n#endif\n",
    "#if CONFIG_CBS_AV1\n    AV_CODEC_ID_AV1,\n#endif\n"
    "#if CONFIG_CBS_BVC2\n    AV_CODEC_ID_BVC2,\n#endif\n")

# 5. libavcodec/cbs_internal.h
sub("libavcodec/cbs_internal.h",
    "extern const CodedBitstreamType ff_cbs_type_av1;\n",
    "extern const CodedBitstreamType ff_cbs_type_av1;\n"
    "extern const CodedBitstreamType ff_cbs_type_bvc2;\n")

# 6. libavcodec/cbs_sei.c (3 处 AV_CODEC_ID_H266)
sub("libavcodec/cbs_sei.c",
    "    case AV_CODEC_ID_H266:\n",
    "    case AV_CODEC_ID_BVC2:\n    case AV_CODEC_ID_H266:\n", count=3)

# 7. libavcodec/codec_id.h —— 追加到 VVC 之后（不改既有枚举值）
sub("libavcodec/codec_id.h",
    "    AV_CODEC_ID_LEAD,\n",
    "    AV_CODEC_ID_LEAD,\n    AV_CODEC_ID_BVC2,\n")

# 8. libavcodec/codec_desc.c —— 必须按 AVCodecID 升序：BVC2 枚举紧跟 LEAD，故插在 LEAD 描述符之后
sub("libavcodec/codec_desc.c",
    "    {\n"
    "        .id        = AV_CODEC_ID_LEAD,\n"
    "        .type      = AVMEDIA_TYPE_VIDEO,\n"
    '        .name      = "lead",\n'
    '        .long_name = NULL_IF_CONFIG_SMALL("LEAD MCMP"),\n'
    "        .props     = AV_CODEC_PROP_INTRA_ONLY | AV_CODEC_PROP_LOSSY,\n"
    "    },\n",
    "    {\n"
    "        .id        = AV_CODEC_ID_LEAD,\n"
    "        .type      = AVMEDIA_TYPE_VIDEO,\n"
    '        .name      = "lead",\n'
    '        .long_name = NULL_IF_CONFIG_SMALL("LEAD MCMP"),\n'
    "        .props     = AV_CODEC_PROP_INTRA_ONLY | AV_CODEC_PROP_LOSSY,\n"
    "    },\n"
    "    {\n"
    "        .id        = AV_CODEC_ID_BVC2,\n"
    "        .type      = AVMEDIA_TYPE_VIDEO,\n"
    '        .name      = "bvc2",\n'
    '        .long_name = NULL_IF_CONFIG_SMALL("byteVC2"),\n'
    "        .props     = AV_CODEC_PROP_LOSSY | AV_CODEC_PROP_REORDER,\n"
    "        .profiles  = NULL_IF_CONFIG_SMALL(ff_vvc_profiles),\n"
    "    },\n")

# 9. libavcodec/h2645_parse.c
sub("libavcodec/h2645_parse.c",
    "        if (codec_id == AV_CODEC_ID_VVC)\n            ret = vvc_parse_nal_header(nal, logctx);\n",
    "        if (codec_id == AV_CODEC_ID_VVC || codec_id == AV_CODEC_ID_BVC2)\n"
    "            ret = vvc_parse_nal_header(nal, logctx);\n")

# 10. libavcodec/cbs_h2645.c
sub("libavcodec/cbs_h2645.c",
    "    if (codec_id == AV_CODEC_ID_VVC)\n        return type >= VVC_OPI_NUT && type <= VVC_SUFFIX_APS_NUT;\n",
    "    if (codec_id == AV_CODEC_ID_VVC || codec_id == AV_CODEC_ID_BVC2)\n"
    "        return type >= VVC_OPI_NUT && type <= VVC_SUFFIX_APS_NUT;\n")

# 新增 cbs_bvc2_split_fragment（插在 ff_cbs_type_h266 定义之前）
bvc2_split = """static int cbs_bvc2_split_fragment(CodedBitstreamContext *ctx,
                                   CodedBitstreamFragment *frag,
                                   int header)
{
    enum AVCodecID codec_id = ctx->codec->codec_id;
    CodedBitstreamH266Context *priv = ctx->priv_data;
    CodedBitstreamH2645Context *h2645 = &priv->common;
    int err;
    int flags = H2645_FLAG_IS_NALFF | H2645_FLAG_SMALL_PADDING | H2645_FLAG_USE_REF;

    h2645->nal_length_size = 4;

    err = ff_h2645_packet_split(&h2645->read_packet,
                                frag->data, frag->data_size,
                                ctx->log_ctx,
                                h2645->nal_length_size,
                                codec_id, flags);
    if (err < 0)
        return err;

    err = cbs_h2645_fragment_add_nals(ctx, frag, &h2645->read_packet);
    if (err < 0)
        return err;

    return 0;
}

const CodedBitstreamType ff_cbs_type_bvc2 = {
    .codec_id          = AV_CODEC_ID_BVC2,

    .priv_data_size    = sizeof(CodedBitstreamH266Context),

    .unit_types        = cbs_h266_unit_types,

    .split_fragment    = &cbs_bvc2_split_fragment,
    .read_unit         = &cbs_h266_read_nal_unit,
    .write_unit        = &cbs_h266_write_nal_unit,
    .assemble_fragment = &cbs_h2645_assemble_fragment,

    .flush             = &cbs_h266_flush,
    .close             = &cbs_h266_close,
};

"""
sub("libavcodec/cbs_h2645.c",
    "const CodedBitstreamType ff_cbs_type_h266 = {\n",
    bvc2_split + "const CodedBitstreamType ff_cbs_type_h266 = {\n")

# 11. libavcodec/vvc/Makefile
sub("libavcodec/vvc/Makefile",
    "OBJS-$(CONFIG_VVC_DECODER)          +=  vvc/dec.o           \\\n",
    "OBJS-$(CONFIG_BVC2_DECODER)         +=  vvc/dec.o           \\\n"
    "                                        vvc/dsp.o           \\\n"
    "                                        vvc/cabac.o         \\\n"
    "                                        vvc/ctu.o           \\\n"
    "                                        vvc/data.o          \\\n"
    "                                        vvc/filter.o        \\\n"
    "                                        vvc/inter.o         \\\n"
    "                                        vvc/intra.o         \\\n"
    "                                        vvc/intra_utils.o   \\\n"
    "                                        vvc/itx_1d.o        \\\n"
    "                                        vvc/mvs.o           \\\n"
    "                                        vvc/ps.o            \\\n"
    "                                        vvc/refs.o          \\\n"
    "                                        vvc/thread.o\n\n"
    "OBJS-$(CONFIG_VVC_DECODER)          +=  vvc/dec.o           \\\n")

# 12. libavcodec/vvc/dec.c
sub("libavcodec/vvc/dec.c",
    "    ret = ff_cbs_init(&s->cbc, AV_CODEC_ID_VVC, avctx);\n",
    "    ret = ff_cbs_init(&s->cbc, avctx->codec_id, avctx);\n")
dec_bvc2 = """
const FFCodec ff_bvc2_decoder = {
    .p.name         = "bvc2",
    .p.long_name    = NULL_IF_CONFIG_SMALL("BVC2"),
    .p.type         = AVMEDIA_TYPE_VIDEO,
    .p.id           = AV_CODEC_ID_BVC2,
    .priv_data_size = sizeof(VVCContext),
    .init           = vvc_decode_init,
    .close          = vvc_decode_free,
    FF_CODEC_DECODE_CB(vvc_decode_frame),
    .flush          = vvc_decode_flush,
    .p.capabilities = AV_CODEC_CAP_DR1 | AV_CODEC_CAP_DELAY | AV_CODEC_CAP_OTHER_THREADS,
    .caps_internal  = FF_CODEC_CAP_EXPORTS_CROPPING | FF_CODEC_CAP_INIT_CLEANUP |
                      FF_CODEC_CAP_AUTO_THREADS,
    .p.profiles     = NULL_IF_CONFIG_SMALL(ff_vvc_profiles),
};
"""
p = ROOT / "libavcodec/vvc/dec.c"
s = p.read_text(encoding="utf-8")
assert s.rstrip().endswith("};"), "dec.c tail"
p.write_text(s.rstrip() + "\n" + dec_bvc2, encoding="utf-8")
print("OK libavcodec/vvc/dec.c (append ff_bvc2_decoder)")

# 13. libavformat/isom_tags.c
sub("libavformat/isom_tags.c",
    "    { AV_CODEC_ID_VVC,  MKTAG('v', 'v', 'c', '1') },\n",
    "    { AV_CODEC_ID_VVC,  MKTAG('v', 'v', 'c', '1') },\n"
    "    { AV_CODEC_ID_BVC2, MKTAG('b', 'v', 'c', '2') },\n")

# 13.5 注意：不要把 bv2C 配置盒读作 extradata。
# librempeg 的 mov demuxer 不传 bv2C；cbs_bvc2_split_fragment 只接受 4 字节长度前缀 NAL，
# 参数集在关键帧中带内读取。若把 bv2C 当 extradata，vvc_decode_init 会解析失败导致解码器打不开。

# 14. config/module.sh —— 启用 GPLv3 + vvc/bvc2 解码器
sub("config/module.sh",
    "export COMMON_FF_CFG_FLAGS=\"$COMMON_FF_CFG_FLAGS --enable-decoder=av1\"\n",
    "export COMMON_FF_CFG_FLAGS=\"$COMMON_FF_CFG_FLAGS --enable-decoder=av1\"\n"
    "export COMMON_FF_CFG_FLAGS=\"$COMMON_FF_CFG_FLAGS --enable-decoder=vvc\"\n"
    "export COMMON_FF_CFG_FLAGS=\"$COMMON_FF_CFG_FLAGS --enable-decoder=bvc2\"\n"
    "export COMMON_FF_CFG_FLAGS=\"$COMMON_FF_CFG_FLAGS --enable-gpl --enable-version3\"\n")

# 13.6 libavformat/protocols.c & allformats.c —— 把 ijk 自研协议/解复用器注册进 FFmpeg 协议表
# （FFmpeg 7.1 fork 只提供了 dummy 定义与 memcpy 注册函数，列表里没有它们，
#   否则 ijkmediadatasource 会报 Protocol not found）
sub("libavformat/protocols.c",
    "extern const URLProtocol ff_ipns_gateway_protocol;\n",
    "extern const URLProtocol ff_ipns_gateway_protocol;\n"
    "extern const URLProtocol ff_ijkmediadatasource_protocol;\n"
    "extern const URLProtocol ff_ijkio_protocol;\n"
    "extern const URLProtocol ff_ijklongurl_protocol;\n"
    "extern const URLProtocol ff_ijktcphook_protocol;\n"
    "extern const URLProtocol ff_ijkhttphook_protocol;\n"
    "extern const URLProtocol ff_ijksegment_protocol;\n")
sub("libavformat/allformats.c",
    "#include \"libavformat/muxer_list.c\"\n",
    "extern const FFInputFormat  ff_ijklas_demuxer;\n"
    "extern const FFInputFormat  ff_ijklivehook_demuxer;\n\n"
    "#include \"libavformat/muxer_list.c\"\n")

print("ALL PATCHES APPLIED")
