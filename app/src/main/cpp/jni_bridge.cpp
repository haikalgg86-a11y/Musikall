#include <jni.h>
#include <cstdint>
extern "C" {
void* decoder_open(const char*); uint32_t decoder_get_sample_rate(const void*); uint32_t decoder_get_channels(const void*);
uint64_t decoder_get_total_frames(const void*); uint32_t decoder_decode_chunk(void*, int16_t*, uint32_t);
int32_t decoder_seek_to_frame(void*, uint64_t); void decoder_close(void*);
int64_t sink_start(int32_t,int32_t); int32_t sink_write(int64_t,const int16_t*,int32_t,int32_t);
int32_t sink_pause(int64_t); int32_t sink_flush(int64_t); int32_t sink_stop(int64_t);
}
extern "C" JNIEXPORT jlong JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeOpen(JNIEnv*e,jobject,jstring p){if(!p)return 0;const char*s=e->GetStringUTFChars(p,nullptr);if(!s)return 0;void*h=decoder_open(s);e->ReleaseStringUTFChars(p,s);return (jlong)h;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeRate(JNIEnv*,jobject,jlong h){return h?decoder_get_sample_rate((void*)h):0;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeChannels(JNIEnv*,jobject,jlong h){return h?decoder_get_channels((void*)h):0;}
extern "C" JNIEXPORT jlong JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeTotal(JNIEnv*,jobject,jlong h){return h?decoder_get_total_frames((void*)h):0;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeRead(JNIEnv*e,jobject,jlong h,jshortArray a,jint f){if(!h||!a||f<=0||e->GetArrayLength(a)<f*2)return -1;jshort*p=e->GetShortArrayElements(a,nullptr);if(!p)return -1;int n=decoder_decode_chunk((void*)h,(int16_t*)p,f);e->ReleaseShortArrayElements(a,p,0);return n;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeSeek(JNIEnv*,jobject,jlong h,jlong f){return h?decoder_seek_to_frame((void*)h,f):-1;}
extern "C" JNIEXPORT void JNICALL Java_com_bitchord_player_audio_RustDecoder_nativeClose(JNIEnv*,jobject,jlong h){if(h)decoder_close((void*)h);}
extern "C" JNIEXPORT jlong JNICALL Java_com_bitchord_player_audio_AaudioSink_nativeStart(JNIEnv*,jobject,jint r,jint c){return sink_start(r,c);}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_AaudioSink_nativeWrite(JNIEnv*e,jobject,jlong h,jshortArray a,jint f,jint t){if(!h||!a||f<=0||e->GetArrayLength(a)<f*2)return -1;jshort*p=e->GetShortArrayElements(a,nullptr);if(!p)return -1;int n=sink_write(h,(int16_t*)p,f,t);e->ReleaseShortArrayElements(a,p,JNI_ABORT);return n;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_AaudioSink_nativePause(JNIEnv*,jobject,jlong h){return h?sink_pause(h):-1;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_AaudioSink_nativeFlush(JNIEnv*,jobject,jlong h){return h?sink_flush(h):-1;}
extern "C" JNIEXPORT jint JNICALL Java_com_bitchord_player_audio_AaudioSink_nativeStop(JNIEnv*,jobject,jlong h){return h?sink_stop(h):-1;}
extern "C" JNIEXPORT jstring JNICALL Java_com_bitchord_player_MainActivity_nativeEngineStatus(JNIEnv*e,jobject){return e->NewStringUTF("Rust decoder + AAudio bridge loaded");}
extern "C" JNIEXPORT jstring JNICALL Java_com_bitchord_player_MainActivity_nativeParseAudioMetadata(JNIEnv*e,jobject,jstring){return e->NewStringUTF("{\"error\":\"Metadata JNI is not connected in this playback build\"}");}
