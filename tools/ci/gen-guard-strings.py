"""Generate the masked-string table used by the guard's probes.

Every literal the guard compares against is stored XOR-masked, so `strings` on the shipped
.so shows nothing useful. Regenerate with: python tools/ci/gen-guard-strings.py
"""
import io
import textwrap

STREAM = bytes([0x5A, 0x37, 0xC1, 0x9E, 0x62, 0x0D, 0xB4, 0x7F,
                0x23, 0xE8, 0x41, 0x96, 0x1C, 0xA5, 0xD3, 0x6B])

STRINGS = {
    "statusPath": "/proc/self/status",
    "tracerField": "TracerPid:",
    "mapsPath": "/proc/self/maps",
    "taskDir": "/proc/self/task",
    "taskComm": "/proc/self/task/%s/comm",
    "preloadVar": "LD_PRELOAD",
    "tokenLabel": "plugin-token|",
    "keyLabel": "plugin/v3|",
    "agentPort": "27042",
    "libNeedles": ["frida", "gadget", "substrate", "xposed", "lsposed", "edxp", "libepic",
                   "libsandhook", "libyahfa", "libpine", "lsplant", "virtualapp", "excelliance",
                   "multidroid"],
    "threadNeedles": ["gum-js-loop", "gum-eval", "pool-frida", "gmain"],
}


def mask(text):
    raw = text.encode("utf-8")
    out = bytes(b ^ STREAM[i % len(STREAM)] ^ ((i * 0x1D) & 0xFF) for i, b in enumerate(raw))
    return raw, out


def entry(name, text, indent="    "):
    raw, masked = mask(text)
    body = ", ".join("0x%02X" % b for b in masked)
    return ("%sinline constexpr Masked %s = {%d, {%s}};\n" % (indent, name, len(raw), body))


parts = ['''// 生成物，不要手改：python tools/ci/gen-guard-strings.py
namespace kp_strings {

// 每个字面量都用同一个滚动流打散，运行期才还原到栈上
struct Masked {
    unsigned char length;
    unsigned char bytes[48];
};

inline constexpr unsigned char stream[16] = {%s};

inline void reveal(const Masked &masked, char *out) {
    for (int i = 0; i < masked.length; ++i) {
        out[i] = static_cast<char>(masked.bytes[i] ^ stream[i %% 16] ^ ((i * 0x1D) & 0xFF));
    }
    out[masked.length] = 0;
}

''' % ", ".join("0x%02X" % b for b in STREAM)]

for name, value in STRINGS.items():
    if isinstance(value, str):
        parts.append(entry(name, value))
    else:
        for index, needle in enumerate(value):
            parts.append(entry("%s%d" % (name, index), needle))
        refs = ", ".join("&%s%d" % (name, i) for i in range(len(value)))
        parts.append("    inline constexpr const Masked *const %s[] = {%s};\n" % (name, refs))

parts.append("}  // namespace kp_strings\n")

target = "app-mobile/src/main/cpp/guard_strings.h"
io.open(target, "w", encoding="utf-8", newline="\n").write("".join(parts))
print("wrote", target, len("".join(parts)), "bytes")
