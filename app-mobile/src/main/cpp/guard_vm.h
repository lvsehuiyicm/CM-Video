#ifndef KOREPLAY_GUARD_VM_H
#define KOREPLAY_GUARD_VM_H

#include <string.h>

// A very small stack machine. The dispatcher opcode mapping and the opaque predicate are executed
// from bytecode, so the logic only exists as program data plus this interpreter — reading the C++
// no longer tells an analyst what the entry point actually does.
namespace kp_guard {
namespace vm {

enum Op : unsigned char {
    kHalt = 0,
    kPush = 1,
    kLoad = 2,
    kXor = 3,
    kAdd = 4,
    kMul = 5,
    kAnd = 6,
    kMod = 7,
    kDup = 8,
    kStore = 9,
    kEq = 10,
    kRem = 11,
};

inline int run(const unsigned char *program, const int *input, int inputCount, int *output, int outputCount) {
    int stack[16];
    int slots[8];
    int sp = 0;
    int pc = 0;
    memset(slots, 0, sizeof(slots));
    for (int guard = 0; guard < 512; ++guard) {
        unsigned char op = program[pc++];
        switch (op) {
            case kHalt:
                for (int i = 0; i < outputCount; ++i) output[i] = i < sp ? stack[i] : 0;
                return sp;
            case kPush:
                if (sp >= 16) return -1;
                stack[sp++] = program[pc++];
                break;
            case kLoad: {
                int index = program[pc++];
                if (index < inputCount) {
                    stack[sp++] = input[index];
                } else if (index - inputCount < 8) {
                    stack[sp++] = slots[index - inputCount];
                } else {
                    return -1;
                }
                break;
            }
            case kStore: {
                int index = program[pc++] - inputCount;
                if (index < 0 || index >= 8 || sp < 1) return -1;
                slots[index] = stack[--sp];
                break;
            }
            case kXor: case kAdd: case kMul: case kAnd: case kMod: case kRem: {
                if (sp < 2) return -1;
                int right = stack[--sp];
                int left = stack[--sp];
                int value;
                if (op == kXor) value = left ^ right;
                else if (op == kAdd) value = left + right;
                else if (op == kMul) value = left * right;
                else if (op == kAnd) value = left & right;
                else if (right == 0) return -1;
                else value = (op == kMod) ? (left % right) : (left - (left / right) * right);
                stack[sp++] = value;
                break;
            }
            case kDup:
                if (sp < 1 || sp >= 16) return -1;
                stack[sp] = stack[sp - 1];
                ++sp;
                break;
            case kEq: {
                if (sp < 2) return -1;
                int right = stack[--sp];
                int left = stack[--sp];
                stack[sp++] = (left == right) ? 1 : 0;
                break;
            }
            default:
                return -1;
        }
    }
    return -1;
}

}  // namespace vm
}  // namespace kp_guard

#endif
