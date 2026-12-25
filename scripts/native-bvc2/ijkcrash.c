// SPDX-License-Identifier: GPL-3.0-only
// 诊断用：IJK 原生层崩溃现场记录（PC/LR/寄存器 + 模块内栈回溯候选）。
//
// 目的：bvc2 档在 ijkplayer 原生解码时可能直接闪退（SIGSEGV/SIGBUS/SIGABRT 等），
// Java 层无法捕获。这里装一个精简信号处理，只用异步信号安全操作把现场写入
// 应用私有目录文件，下次启动由 PlayerDiagLog 读回并入诊断日志。
// 仅当故障 PC 落在 ijk 三件 so 内才记录，避免干扰 ART 的 SIGSEGV 隐式判空机制。

#include <signal.h>
#include <stdint.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <ucontext.h>
#include <link.h>

#define CRASH_FILE "/data/data/com.duanjuwu.watch/files/ijk_crash.txt"
#define MAX_MODULES 6
#define OUT_CAP 7168
#define ALTSTACK_SIZE 65536
#define MAX_STACK_WORDS 96

typedef struct {
    uintptr_t base;
    uintptr_t end;
    char name[16];
} CrashModule;

static CrashModule g_mods[MAX_MODULES];
static int g_mod_count;
static char g_altstack[ALTSTACK_SIZE];
static volatile sig_atomic_t g_in_handler;
static struct sigaction g_prev_sa[NSIG];

static int crash_name_has(const char *hay, const char *needle)
{
    if (!hay || !needle || !*needle)
        return 0;
    size_t nl = strlen(needle);
    for (const char *p = hay; *p; p++) {
        size_t i = 0;
        while (i < nl && p[i] == needle[i])
            i++;
        if (i == nl)
            return 1;
    }
    return 0;
}

static int crash_phdr_cb(struct dl_phdr_info *info, size_t size, void *data)
{
    (void)size;
    (void)data;
    const char *n = info ? info->dlpi_name : NULL;
    const char *shortn = NULL;
    if (!n || !n[0])
        return 0;
    if (crash_name_has(n, "libijkplayer.so"))
        shortn = "ijkplayer";
    else if (crash_name_has(n, "libijkffmpeg.so"))
        shortn = "ijkffmpeg";
    else if (crash_name_has(n, "libijksdl.so"))
        shortn = "ijksdl";
    else if (crash_name_has(n, "libc.so"))
        shortn = "libc";
    else
        return 0;

    uintptr_t lo = UINTPTR_MAX, hi = 0;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *ph = &info->dlpi_phdr[i];
        if (ph->p_type != PT_LOAD)
            continue;
        uintptr_t s = info->dlpi_addr + ph->p_vaddr;
        uintptr_t e = s + ph->p_memsz;
        if (s < lo)
            lo = s;
        if (e > hi)
            hi = e;
    }
    if (lo == UINTPTR_MAX || g_mod_count >= MAX_MODULES)
        return 1;

    CrashModule *m = &g_mods[g_mod_count++];
    m->base = lo;
    m->end = hi;
    int i = 0;
    for (; shortn[i] && i < (int)sizeof(m->name) - 1; i++)
        m->name[i] = shortn[i];
    m->name[i] = 0;
    return 0;
}

static int crash_find_module(uintptr_t addr, const char **name, uintptr_t *off)
{
    for (int i = 0; i < g_mod_count; i++) {
        if (addr >= g_mods[i].base && addr < g_mods[i].end) {
            if (name)
                *name = g_mods[i].name;
            if (off)
                *off = addr - g_mods[i].base;
            return 1;
        }
    }
    return 0;
}

typedef struct {
    char *buf;
    int len;
    int cap;
} CrashOut;

static void out_ch(CrashOut *o, char c)
{
    if (o->len < o->cap - 1)
        o->buf[o->len++] = c;
}

static void out_str(CrashOut *o, const char *s)
{
    if (!s)
        return;
    while (*s)
        out_ch(o, *s++);
}

static void out_hex(CrashOut *o, uint64_t v)
{
    static const char digits[] = "0123456789abcdef";
    char tmp[18];
    int n = 0;
    if (v == 0) {
        out_ch(o, '0');
        return;
    }
    while (v && n < 16) {
        tmp[n++] = digits[v & 0xf];
        v >>= 4;
    }
    while (n > 0)
        out_ch(o, tmp[--n]);
}

static void out_dec(CrashOut *o, int v)
{
    char tmp[12];
    int n = 0;
    unsigned u = v < 0 ? (unsigned)(-v) : (unsigned)v;
    if (v < 0)
        out_ch(o, '-');
    if (u == 0) {
        out_ch(o, '0');
        return;
    }
    while (u && n < 10) {
        tmp[n++] = (char)('0' + (u % 10));
        u /= 10;
    }
    while (n > 0)
        out_ch(o, tmp[--n]);
}

static void out_addr(CrashOut *o, uintptr_t v)
{
    const char *name = NULL;
    uintptr_t off = 0;
    if (crash_find_module(v, &name, &off)) {
        out_str(o, name);
        out_str(o, "+0x");
        out_hex(o, off);
    } else {
        out_str(o, "0x");
        out_hex(o, v);
    }
}

static int crash_addr_is_ours(uintptr_t v)
{
    const char *name = NULL;
    if (!crash_find_module(v, &name, NULL))
        return 0;
    // libc 不算：libc 里的 abort 可能是 av_assert0 也可能是别处，仍按我们处理
    return name[0] != 'l';
}

static void crash_write_all(const char *buf, int len)
{
    int fd = open(CRASH_FILE, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (fd < 0)
        return;
    int off = 0;
    while (off < len) {
        ssize_t n = write(fd, buf + off, (size_t)(len - off));
        if (n <= 0)
            break;
        off += (int)n;
    }
    close(fd);
}

static void crash_handler(int sig, siginfo_t *si, void *uctx)
{
    ucontext_t *uc = (ucontext_t *)uctx;
    uintptr_t pc = 0, lr = 0, sp = 0, fp = 0;

#if defined(__aarch64__)
    if (uc) {
        pc = (uintptr_t)uc->uc_mcontext.pc;
        lr = (uintptr_t)uc->uc_mcontext.regs[30];
        sp = (uintptr_t)uc->uc_mcontext.sp;
        fp = (uintptr_t)uc->uc_mcontext.regs[29];
    }
#endif

    // 非我们库内的 SIGSEGV（例如 ART 隐式判空）交还给原处理器
    if (sig == SIGSEGV && !crash_addr_is_ours(pc)) {
        struct sigaction *old = &g_prev_sa[sig];
        if (old->sa_flags & SA_SIGINFO) {
            if (old->sa_sigaction && old->sa_sigaction != (void *)crash_handler) {
                old->sa_sigaction(sig, si, uctx);
                return;
            }
        } else if (old->sa_handler == SIG_IGN) {
            return;
        } else if (old->sa_handler && old->sa_handler != SIG_DFL) {
            old->sa_handler(sig);
            return;
        }
        signal(sig, SIG_DFL);
        raise(sig);
        return;
    }

    if (g_in_handler) {
        _exit(139);
        return;
    }
    g_in_handler = 1;

    char buf[OUT_CAP];
    CrashOut o = { buf, 0, OUT_CAP };
    out_str(&o, "IJK_NATIVE_CRASH sig=");
    out_dec(&o, sig);
    out_str(&o, " fault=");
    out_addr(&o, (uintptr_t)(si ? si->si_addr : 0));
    out_str(&o, "\npc=");
    out_addr(&o, pc);
    out_str(&o, " lr=");
    out_addr(&o, lr);
    out_str(&o, " sp=0x");
    out_hex(&o, sp);
    out_str(&o, " fp=0x");
    out_hex(&o, fp);

#if defined(__aarch64__)
    for (int i = 0; i <= 28; i++) {
        if (i % 4 == 0) {
            out_str(&o, "\nx");
            out_dec(&o, i);
            out_str(&o, "=");
        } else {
            out_str(&o, " x");
            out_dec(&o, i);
            out_str(&o, "=");
        }
        out_addr(&o, (uintptr_t)uc->uc_mcontext.regs[i]);
    }
#endif

    out_str(&o, "\nmods");
    for (int i = 0; i < g_mod_count; i++) {
        out_str(&o, " ");
        out_str(&o, g_mods[i].name);
        out_str(&o, "@0x");
        out_hex(&o, g_mods[i].base);
    }

    // 栈上落在我们模块内的字：多为返回地址，可离线 addr2line 定位崩溃调用链
    out_str(&o, "\nstack:");
    if (sp >= 0x1000 && sp < 0xf0000000UL) {
        volatile uintptr_t *p = (volatile uintptr_t *)sp;
        int printed = 0;
        for (int i = 0; i < MAX_STACK_WORDS; i++) {
            uintptr_t v = p[i];
            const char *name = NULL;
            if (!crash_find_module(v, &name, NULL) || name[0] == 'l')
                continue;
            out_str(&o, " ");
            out_addr(&o, v);
            if (++printed % 4 == 0)
                out_str(&o, "\n      ");
            else
                out_str(&o, ",");
        }
    }
    out_str(&o, "\nEND\n");

    crash_write_all(buf, o.len);

    // 交还默认处置，让系统照常记录 tombstones
    signal(sig, SIG_DFL);
    raise(sig);
    _exit(128 + sig);
}

__attribute__((constructor))
static void ijkcrash_install(void)
{
    g_mod_count = 0;
    dl_iterate_phdr(crash_phdr_cb, NULL);

    stack_t ss;
    ss.ss_sp = g_altstack;
    ss.ss_size = ALTSTACK_SIZE;
    ss.ss_flags = 0;
    sigaltstack(&ss, NULL);

    static const int sigs[] = { SIGSEGV, SIGBUS, SIGABRT, SIGILL, SIGFPE, SIGTRAP };
    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_sigaction = crash_handler;
    sigemptyset(&sa.sa_mask);
    sa.sa_flags = SA_SIGINFO | SA_ONSTACK;
    for (unsigned i = 0; i < sizeof(sigs) / sizeof(sigs[0]); i++) {
        struct sigaction old;
        memset(&old, 0, sizeof(old));
        if (sigaction(sigs[i], NULL, &old) == 0)
            g_prev_sa[sigs[i]] = old;
        sigaction(sigs[i], &sa, NULL);
    }
}
