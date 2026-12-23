#ifndef KOREPLAY_GUARD_AES_H
#define KOREPLAY_GUARD_AES_H

#include <string.h>

// AES-128-GCM decryption inside the guard: plugin payloads never pass through a Java Cipher,
// so hooking javax.crypto gives nothing, and the per-plugin key never leaves native code.
namespace kp_guard {
namespace aes {

static const unsigned char kSbox[256] = {
    0x63, 0x7c, 0x77, 0x7b, 0xf2, 0x6b, 0x6f, 0xc5, 0x30, 0x01, 0x67, 0x2b, 0xfe, 0xd7, 0xab, 0x76,
    0xca, 0x82, 0xc9, 0x7d, 0xfa, 0x59, 0x47, 0xf0, 0xad, 0xd4, 0xa2, 0xaf, 0x9c, 0xa4, 0x72, 0xc0,
    0xb7, 0xfd, 0x93, 0x26, 0x36, 0x3f, 0xf7, 0xcc, 0x34, 0xa5, 0xe5, 0xf1, 0x71, 0xd8, 0x31, 0x15,
    0x04, 0xc7, 0x23, 0xc3, 0x18, 0x96, 0x05, 0x9a, 0x07, 0x12, 0x80, 0xe2, 0xeb, 0x27, 0xb2, 0x75,
    0x09, 0x83, 0x2c, 0x1a, 0x1b, 0x6e, 0x5a, 0xa0, 0x52, 0x3b, 0xd6, 0xb3, 0x29, 0xe3, 0x2f, 0x84,
    0x53, 0xd1, 0x00, 0xed, 0x20, 0xfc, 0xb1, 0x5b, 0x6a, 0xcb, 0xbe, 0x39, 0x4a, 0x4c, 0x58, 0xcf,
    0xd0, 0xef, 0xaa, 0xfb, 0x43, 0x4d, 0x33, 0x85, 0x45, 0xf9, 0x02, 0x7f, 0x50, 0x3c, 0x9f, 0xa8,
    0x51, 0xa3, 0x40, 0x8f, 0x92, 0x9d, 0x38, 0xf5, 0xbc, 0xb6, 0xda, 0x21, 0x10, 0xff, 0xf3, 0xd2,
    0xcd, 0x0c, 0x13, 0xec, 0x5f, 0x97, 0x44, 0x17, 0xc4, 0xa7, 0x7e, 0x3d, 0x64, 0x5d, 0x19, 0x73,
    0x60, 0x81, 0x4f, 0xdc, 0x22, 0x2a, 0x90, 0x88, 0x46, 0xee, 0xb8, 0x14, 0xde, 0x5e, 0x0b, 0xdb,
    0xe0, 0x32, 0x3a, 0x0a, 0x49, 0x06, 0x24, 0x5c, 0xc2, 0xd3, 0xac, 0x62, 0x91, 0x95, 0xe4, 0x79,
    0xe7, 0xc8, 0x37, 0x6d, 0x8d, 0xd5, 0x4e, 0xa9, 0x6c, 0x56, 0xf4, 0xea, 0x65, 0x7a, 0xae, 0x08,
    0xba, 0x78, 0x25, 0x2e, 0x1c, 0xa6, 0xb4, 0xc6, 0xe8, 0xdd, 0x74, 0x1f, 0x4b, 0xbd, 0x8b, 0x8a,
    0x70, 0x3e, 0xb5, 0x66, 0x48, 0x03, 0xf6, 0x0e, 0x61, 0x35, 0x57, 0xb9, 0x86, 0xc1, 0x1d, 0x9e,
    0xe1, 0xf8, 0x98, 0x11, 0x69, 0xd9, 0x8e, 0x94, 0x9b, 0x1e, 0x87, 0xe9, 0xce, 0x55, 0x28, 0xdf,
    0x8c, 0xa1, 0x89, 0x0d, 0xbf, 0xe6, 0x42, 0x68, 0x41, 0x99, 0x2d, 0x0f, 0xb0, 0x54, 0xbb, 0x16,
};

inline unsigned char xtime(unsigned char value) {
    return (unsigned char) ((value << 1) ^ ((value & 0x80) ? 0x1b : 0));
}

inline int expandKey(const unsigned char *key, int keyLength, unsigned char *roundKeys) {
    const int nk = keyLength / 4;
    const int rounds = nk + 6;
    const int total = 4 * (rounds + 1);
    memcpy(roundKeys, key, (size_t) keyLength);
    unsigned char temp[4];
    unsigned char rcon = 1;
    for (int word = nk; word < total; ++word) {
        int previous = (word - 1) * 4;
        temp[0] = roundKeys[previous];
        temp[1] = roundKeys[previous + 1];
        temp[2] = roundKeys[previous + 2];
        temp[3] = roundKeys[previous + 3];
        if (word % nk == 0) {
            unsigned char first = temp[0];
            temp[0] = (unsigned char) (kSbox[temp[1]] ^ rcon);
            temp[1] = kSbox[temp[2]];
            temp[2] = kSbox[temp[3]];
            temp[3] = kSbox[first];
            rcon = xtime(rcon);
        } else if (nk > 6 && word % nk == 4) {
            temp[0] = kSbox[temp[0]];
            temp[1] = kSbox[temp[1]];
            temp[2] = kSbox[temp[2]];
            temp[3] = kSbox[temp[3]];
        }
        for (int i = 0; i < 4; ++i) {
            int index = word * 4 + i;
            roundKeys[index] = (unsigned char) (roundKeys[index - keyLength] ^ temp[i]);
        }
    }
    return rounds;
}

// The ARMv8 AESE/AESMC sequence needs InvMixColumns-transformed round keys; until that is
// implemented and verified against the table cipher, the hardware path stays off.
#if defined(__aarch64__) && defined(__ARM_FEATURE_CRYPTO) && defined(KOREPLAY_AES_HW_EXPERIMENTAL)
#define KOREPLAY_AES_HW 1
#include <arm_neon.h>

// AESE = AddRoundKey + SubBytes + ShiftRows, AESMC = MixColumns. ~1 GB/s instead of table lookups.
inline void encryptBlockHw(const unsigned char *roundKeys, int rounds, const unsigned char *input,
                           unsigned char *out) {
    uint8x16_t state = veorq_u8(vld1q_u8(input), vld1q_u8(roundKeys));
    for (int round = 1; round < rounds; ++round) {
        state = vaesmcq_u8(vaeseq_u8(state, vld1q_u8(roundKeys + round * 16)));
    }
    state = vaeseq_u8(state, vld1q_u8(roundKeys + rounds * 16));
    vst1q_u8(out, state);
}
#endif

// Te0[b] = {2b, b, b, 3b}; Te1..Te3 are its byte rotations. Encryption is then 16 lookups a round.
inline unsigned int tableWord(unsigned char a0, unsigned char a1, unsigned char a2, unsigned char a3) {
    return ((unsigned int) a0 << 24) | ((unsigned int) a1 << 16) | ((unsigned int) a2 << 8) | a3;
}

inline void buildTables(unsigned int *tables) {
    for (int value = 0; value < 256; ++value) {
        unsigned char s = kSbox[value];
        unsigned char s2 = xtime(s);
        unsigned char s3 = (unsigned char) (s2 ^ s);
        tables[value] = tableWord(s2, s, s, s3);
    }
    for (int value = 0; value < 256; ++value) {
        unsigned int v = tables[value];
        tables[256 + value] = (v >> 8) | (v << 24);
        tables[512 + value] = (v >> 16) | (v << 16);
        tables[768 + value] = (v >> 24) | (v << 8);
    }
}

inline void encryptBlock(const unsigned int *tables, const unsigned char *roundKeys, int rounds,
                         const unsigned char *input, unsigned char *out) {
    unsigned int k0, k1, k2, k3;
    unsigned int s0 = ((unsigned int) input[0] << 24) | ((unsigned int) input[1] << 16) |
                      ((unsigned int) input[2] << 8) | input[3];
    unsigned int s1 = ((unsigned int) input[4] << 24) | ((unsigned int) input[5] << 16) |
                      ((unsigned int) input[6] << 8) | input[7];
    unsigned int s2 = ((unsigned int) input[8] << 24) | ((unsigned int) input[9] << 16) |
                      ((unsigned int) input[10] << 8) | input[11];
    unsigned int s3 = ((unsigned int) input[12] << 24) | ((unsigned int) input[13] << 16) |
                      ((unsigned int) input[14] << 8) | input[15];
    unsigned int keyWords[60];
    for (int i = 0; i < 4 * (rounds + 1); ++i) {
        keyWords[i] = ((unsigned int) roundKeys[i * 4] << 24) | ((unsigned int) roundKeys[i * 4 + 1] << 16) |
                      ((unsigned int) roundKeys[i * 4 + 2] << 8) | roundKeys[i * 4 + 3];
    }
#define KP_LOAD_KEY(n) \
    k0 = keyWords[(n) * 4]; k1 = keyWords[(n) * 4 + 1]; k2 = keyWords[(n) * 4 + 2]; k3 = keyWords[(n) * 4 + 3]
    KP_LOAD_KEY(0);
    s0 ^= k0; s1 ^= k1; s2 ^= k2; s3 ^= k3;
    for (int round = 1; round < rounds; ++round) {
        unsigned int t0 = tables[(s0 >> 24)] ^ tables[256 + ((s1 >> 16) & 0xff)] ^
                          tables[512 + ((s2 >> 8) & 0xff)] ^ tables[768 + (s3 & 0xff)];
        unsigned int t1 = tables[(s1 >> 24)] ^ tables[256 + ((s2 >> 16) & 0xff)] ^
                          tables[512 + ((s3 >> 8) & 0xff)] ^ tables[768 + (s0 & 0xff)];
        unsigned int t2 = tables[(s2 >> 24)] ^ tables[256 + ((s3 >> 16) & 0xff)] ^
                          tables[512 + ((s0 >> 8) & 0xff)] ^ tables[768 + (s1 & 0xff)];
        unsigned int t3 = tables[(s3 >> 24)] ^ tables[256 + ((s0 >> 16) & 0xff)] ^
                          tables[512 + ((s1 >> 8) & 0xff)] ^ tables[768 + (s2 & 0xff)];
        KP_LOAD_KEY(round);
        s0 = t0 ^ k0; s1 = t1 ^ k1; s2 = t2 ^ k2; s3 = t3 ^ k3;
    }
    KP_LOAD_KEY(rounds);
    unsigned int f0 = ((unsigned int) kSbox[(s0 >> 24) & 0xff] << 24) | ((unsigned int) kSbox[(s1 >> 16) & 0xff] << 16) |
                      ((unsigned int) kSbox[(s2 >> 8) & 0xff] << 8) | kSbox[s3 & 0xff];
    unsigned int f1 = ((unsigned int) kSbox[(s1 >> 24) & 0xff] << 24) | ((unsigned int) kSbox[(s2 >> 16) & 0xff] << 16) |
                      ((unsigned int) kSbox[(s3 >> 8) & 0xff] << 8) | kSbox[s0 & 0xff];
    unsigned int f2 = ((unsigned int) kSbox[(s2 >> 24) & 0xff] << 24) | ((unsigned int) kSbox[(s3 >> 16) & 0xff] << 16) |
                      ((unsigned int) kSbox[(s0 >> 8) & 0xff] << 8) | kSbox[s1 & 0xff];
    unsigned int f3 = ((unsigned int) kSbox[(s3 >> 24) & 0xff] << 24) | ((unsigned int) kSbox[(s0 >> 16) & 0xff] << 16) |
                      ((unsigned int) kSbox[(s1 >> 8) & 0xff] << 8) | kSbox[s2 & 0xff];
    f0 ^= k0; f1 ^= k1; f2 ^= k2; f3 ^= k3;
    unsigned int words[4] = {f0, f1, f2, f3};
    for (int i = 0; i < 4; ++i) {
        out[i * 4 + 0] = (unsigned char) (words[i] >> 24);
        out[i * 4 + 1] = (unsigned char) (words[i] >> 16);
        out[i * 4 + 2] = (unsigned char) (words[i] >> 8);
        out[i * 4 + 3] = (unsigned char) words[i];
    }
#undef KP_LOAD_KEY
}

inline void ghashMultiplySlow(unsigned char *x, const unsigned char *h) {
    unsigned char z[16];
    unsigned char v[16];
    memset(z, 0, sizeof(z));
    memcpy(v, h, sizeof(v));
    for (int i = 0; i < 128; ++i) {
        if ((x[i / 8] >> (7 - (i % 8))) & 1) {
            for (int j = 0; j < 16; ++j) z[j] ^= v[j];
        }
        bool lsb = (v[15] & 1) != 0;
        for (int j = 15; j > 0; --j) v[j] = (unsigned char) ((v[j] >> 1) | ((v[j - 1] & 1) << 7));
        v[0] >>= 1;
        if (lsb) v[0] ^= 0xe1;
    }
    memcpy(x, z, sizeof(z));
}

/** table[i][b] = (b placed in byte i of the block) * H, so one block multiply is 16 lookups. */
inline void ghashSetup(const unsigned char *h, unsigned char *table) {
    for (int position = 0; position < 16; ++position) {
        for (int value = 0; value < 256; ++value) {
            unsigned char block[16];
            memset(block, 0, sizeof(block));
            block[position] = (unsigned char) value;
            ghashMultiplySlow(block, h);
            memcpy(table + (position * 256 + value) * 16, block, 16);
        }
    }
}

inline void ghashMultiplyTable(unsigned char *x, const unsigned char *table) {
    unsigned char result[16];
    memset(result, 0, sizeof(result));
    for (int position = 0; position < 16; ++position) {
        const unsigned char *entry = table + (position * 256 + x[position]) * 16;
        for (int j = 0; j < 16; ++j) result[j] ^= entry[j];
    }
    memcpy(x, result, sizeof(result));
}

inline void ghashUpdate(unsigned char *y, const unsigned char *h, const unsigned char *table,
                        const unsigned char *data, size_t length) {
    unsigned char block[16];
    size_t offset = 0;
    while (offset < length) {
        size_t chunk = (length - offset) < 16 ? (length - offset) : 16;
        memset(block, 0, sizeof(block));
        memcpy(block, data + offset, chunk);
        for (int i = 0; i < 16; ++i) y[i] ^= block[i];
        if (table != nullptr) {
            ghashMultiplyTable(y, table);
        } else {
            ghashMultiplySlow(y, h);
        }
        offset += chunk;
    }
}

/** Decrypts an AES-128-GCM payload. Returns false when the tag does not match. */
inline bool decryptGcm(const unsigned char *key, int keyLength, const unsigned char *iv, int ivLength,
                       const unsigned char *aad, size_t aadLength, const unsigned char *ciphertext, size_t length,
                       unsigned char *plain) {
    if ((keyLength != 16 && keyLength != 32) || ivLength != 12 || length > (256u << 20)) return false;
    unsigned char roundKeys[240];
    int rounds = expandKey(key, keyLength, roundKeys);
#if !defined(KOREPLAY_AES_HW)
    auto *tables = new unsigned int[1024];
    buildTables(tables);
#endif

    unsigned char h[16];
    unsigned char zero[16];
    memset(zero, 0, sizeof(zero));
#if defined(KOREPLAY_AES_HW)
    encryptBlockHw(roundKeys, rounds, zero, h);
#else
    encryptBlock(tables, roundKeys, rounds, zero, h);
#endif
    auto *table = new unsigned char[16 * 256 * 16];
    ghashSetup(h, table);

    unsigned char j0[16];
    memcpy(j0, iv, 12);
    j0[12] = 0;
    j0[13] = 0;
    j0[14] = 0;
    j0[15] = 1;

    unsigned char counter[16];
    memcpy(counter, j0, 16);
    unsigned char stream[16];
    size_t offset = 0;
    while (offset < length) {
        counter[15] = (unsigned char) (counter[15] + 1);
        if (counter[15] == 0) {
            counter[14] = (unsigned char) (counter[14] + 1);
            if (counter[14] == 0) {
                counter[13] = (unsigned char) (counter[13] + 1);
                if (counter[13] == 0) counter[12] = (unsigned char) (counter[12] + 1);
            }
        }
#if defined(KOREPLAY_AES_HW)
        encryptBlockHw(roundKeys, rounds, counter, stream);
#else
        encryptBlock(tables, roundKeys, rounds, counter, stream);
#endif
        size_t chunk = (length - offset) < 16 ? (length - offset) : 16;
        for (size_t i = 0; i < chunk; ++i) plain[offset + i] = (unsigned char) (ciphertext[offset + i] ^ stream[i]);
        offset += chunk;
    }

    unsigned char tag[16];
    memset(tag, 0, sizeof(tag));
    ghashUpdate(tag, h, table, aad, aadLength);
    ghashUpdate(tag, h, table, ciphertext, length);
    unsigned char lengths[16];
    memset(lengths, 0, sizeof(lengths));
    unsigned long long aadBits = (unsigned long long) aadLength * 8;
    unsigned long long textBits = (unsigned long long) length * 8;
    for (int i = 0; i < 8; ++i) {
        lengths[7 - i] = (unsigned char) ((aadBits >> (8 * i)) & 0xff);
        lengths[15 - i] = (unsigned char) ((textBits >> (8 * i)) & 0xff);
    }
    for (int i = 0; i < 16; ++i) tag[i] ^= lengths[i];
    ghashMultiplyTable(tag, table);
    unsigned char mask[16];
#if defined(KOREPLAY_AES_HW)
    encryptBlockHw(roundKeys, rounds, j0, mask);
#else
    encryptBlock(tables, roundKeys, rounds, j0, mask);
#endif
    unsigned char expected[16];
    unsigned char difference = 0;
    for (int i = 0; i < 16; ++i) {
        expected[i] = (unsigned char) (tag[i] ^ mask[i]);
        difference |= expected[i];
    }

    unsigned char stored = 0;
    // The caller appends the 16-byte tag after the ciphertext.
    for (int i = 0; i < 16; ++i) stored |= (unsigned char) (ciphertext[length + i] ^ expected[i]);
    memset(roundKeys, 0, sizeof(roundKeys));
    memset(h, 0, sizeof(h));
    delete[] table;
#if !defined(KOREPLAY_AES_HW)
    delete[] tables;
#endif
    (void) difference;
    return stored == 0;
}

}  // namespace aes
}  // namespace kp_guard

#endif
