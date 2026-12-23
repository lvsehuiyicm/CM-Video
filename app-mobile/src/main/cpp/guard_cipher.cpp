// AES-GCM 批量解密单独成编译单元：这是纯算力代码，混淆它只会拖慢启动。
#include "guard_aes.h"

extern "C" bool kpDecryptGcm(const unsigned char *key, int keyLength, const unsigned char *iv, int ivLength,
                             const unsigned char *aad, size_t aadLength, const unsigned char *ciphertext,
                             size_t length, unsigned char *plain) {
    return kp_guard::aes::decryptGcm(key, keyLength, iv, ivLength, aad, aadLength, ciphertext, length, plain);
}
