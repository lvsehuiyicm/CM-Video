#include <jni.h>
#include <libdovi/rpu_parser.h>

// Input is a single Annex B access unit from the enhancement stream.
static DoviRpuOpaque* parseRpu(JNIEnv* env, jbyteArray sample) {
    const int length = env->GetArrayLength(sample);
    jbyte* bytes = env->GetByteArrayElements(sample, nullptr);
    if (!bytes) return nullptr;
    const auto* data = reinterpret_cast<const uint8_t*>(bytes);
    int start = -1;
    int end = length;
    for (int i = 0; i + 4 < length; ++i) {
        if (data[i] != 0 || data[i + 1] != 0 || data[i + 2] != 1) continue;
        if (start >= 0) {
            end = i;
            break;
        }
        if (((data[i + 3] >> 1) & 63) == 62) start = i + 3;
    }
    while (end > 0 && data[end - 1] == 0) --end;
    DoviRpuOpaque* rpu = nullptr;
    if (start >= 0 && end - start > 2) {
        rpu = dovi_parse_unspec62_nalu(data + start, end - start);
    }
    env->ReleaseByteArrayElements(sample, bytes, JNI_ABORT);
    return rpu;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_xyz_doikki_videoplayer_exo_DiscDolbyVision_convertRpu(JNIEnv* env, jclass, jbyteArray sample) {
    DoviRpuOpaque* rpu = parseRpu(env, sample);
    if (!rpu) return nullptr;
    jbyteArray result = nullptr;
    if (dovi_convert_rpu_with_mode(rpu, 2) == 0) {
        const DoviData* output = dovi_write_unspec62_nalu(rpu);
        if (output) {
            const jbyte prefix[] = {0, 0, 0, 1};
            result = env->NewByteArray(4 + output->len);
            if (result) {
                env->SetByteArrayRegion(result, 0, 4, prefix);
                env->SetByteArrayRegion(result, 4, output->len,
                                        reinterpret_cast<const jbyte*>(output->data));
            }
            dovi_data_free(output);
        }
    }
    dovi_rpu_free(rpu);
    return result;
}
