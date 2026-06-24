#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <jni.h>

#include <cstring>
#include <memory>
#include <string>

#include "ncnn/net.h"

namespace {

constexpr const char* kTag = "NcnnDetectorBridge";

struct DetectorHandle {
    ncnn::Net net;
    std::string input_name;
    std::string output_name;
};

std::string toStdString(JNIEnv* env, jstring value) {
    if (value == nullptr) {
        return "";
    }
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars != nullptr ? chars : "";
    if (chars != nullptr) {
        env->ReleaseStringUTFChars(value, chars);
    }
    return result;
}

void throwIllegalState(JNIEnv* env, const std::string& message) {
    jclass exceptionClass = env->FindClass("java/lang/IllegalStateException");
    if (exceptionClass != nullptr) {
        env->ThrowNew(exceptionClass, message.c_str());
    }
}

DetectorHandle* asHandle(jlong handle) {
    return reinterpret_cast<DetectorHandle*>(handle);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_ai_onnxruntime_example_objectdetection_NcnnDetectorBridge_nativeCreate(
    JNIEnv* env,
    jobject,
    jobject asset_manager,
    jstring param_path,
    jstring bin_path,
    jstring input_name,
    jstring output_name,
    jint num_threads) {

    AAssetManager* manager = AAssetManager_fromJava(env, asset_manager);
    if (manager == nullptr) {
        throwIllegalState(env, "Unable to access Android assets");
        return 0;
    }

    auto detector = std::make_unique<DetectorHandle>();
    detector->input_name = toStdString(env, input_name);
    detector->output_name = toStdString(env, output_name);
    detector->net.opt.num_threads = num_threads > 0 ? num_threads : 2;
    detector->net.opt.use_vulkan_compute = false;

    const std::string param = toStdString(env, param_path);
    const std::string bin = toStdString(env, bin_path);
    int result = detector->net.load_param(manager, param.c_str());
    if (result != 0) {
        throwIllegalState(env, "NCNN load_param failed: " + std::to_string(result));
        return 0;
    }

    result = detector->net.load_model(manager, bin.c_str());
    if (result != 0) {
        throwIllegalState(env, "NCNN load_model failed: " + std::to_string(result));
        return 0;
    }

    __android_log_print(
        ANDROID_LOG_INFO,
        kTag,
        "Loaded NCNN model param=%s bin=%s input=%s output=%s threads=%d",
        param.c_str(),
        bin.c_str(),
        detector->input_name.c_str(),
        detector->output_name.c_str(),
        detector->net.opt.num_threads
    );
    return reinterpret_cast<jlong>(detector.release());
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_ai_onnxruntime_example_objectdetection_NcnnDetectorBridge_nativeDetect(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray input,
    jint width,
    jint height) {

    DetectorHandle* detector = asHandle(handle);
    if (detector == nullptr) {
        throwIllegalState(env, "NCNN detector has been closed");
        return nullptr;
    }

    const jsize input_length = env->GetArrayLength(input);
    const jsize expected_length = 3 * width * height;
    if (input_length != expected_length) {
        throwIllegalState(
            env,
            "Expected NCNN input tensor with " + std::to_string(expected_length) +
                " values, got " + std::to_string(input_length)
        );
        return nullptr;
    }

    jfloat* input_values = env->GetFloatArrayElements(input, nullptr);
    if (input_values == nullptr) {
        throwIllegalState(env, "Unable to access NCNN input tensor");
        return nullptr;
    }

    ncnn::Mat in(width, height, 3, input_values, static_cast<size_t>(sizeof(float)));
    ncnn::Extractor extractor = detector->net.create_extractor();
    int result = extractor.input(detector->input_name.c_str(), in);
    env->ReleaseFloatArrayElements(input, input_values, JNI_ABORT);
    if (result != 0) {
        throwIllegalState(env, "NCNN input failed: " + std::to_string(result));
        return nullptr;
    }

    ncnn::Mat out;
    result = extractor.extract(detector->output_name.c_str(), out);
    if (result != 0) {
        throwIllegalState(env, "NCNN extract failed: " + std::to_string(result));
        return nullptr;
    }

    const int output_length = static_cast<int>(out.total());
    jfloatArray output = env->NewFloatArray(output_length);
    if (output == nullptr) {
        return nullptr;
    }
    env->SetFloatArrayRegion(output, 0, output_length, static_cast<const jfloat*>(out.data));
    return output;
}

extern "C" JNIEXPORT void JNICALL
Java_ai_onnxruntime_example_objectdetection_NcnnDetectorBridge_nativeRelease(
    JNIEnv*,
    jobject,
    jlong handle) {
    delete asHandle(handle);
}
