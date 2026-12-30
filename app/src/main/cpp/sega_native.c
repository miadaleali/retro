#include <jni.h>
#include <android/native_window_jni.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <dlfcn.h>
#include <string.h>

// Shared libretro ABI for the packaged cartridge cores.
struct system_info { const char *name,*version,*extensions; bool fullpath,block_extract; };
extern void retro_get_system_info(struct system_info*);
struct game_info { const char *path; const void *data; size_t size; const char *meta; };
struct av_info {
    struct { unsigned w,h,max_w,max_h; float aspect; } geometry;
    struct { double fps, sample_rate; } timing;
};
extern void retro_set_environment(bool (*)(unsigned,void*));
extern void retro_set_video_refresh(void (*)(const void*,unsigned,unsigned,size_t));
extern void retro_set_audio_sample(void (*)(int16_t,int16_t));
extern void retro_set_audio_sample_batch(size_t (*)(const int16_t*,size_t));
extern void retro_set_input_poll(void (*)(void));
extern void retro_set_input_state(int16_t (*)(unsigned,unsigned,unsigned,unsigned));
extern void retro_init(void), retro_deinit(void), retro_unload_game(void), retro_run(void);
extern void retro_set_controller_port_device(unsigned,unsigned);
extern bool retro_load_game(const struct game_info*);
extern void retro_get_system_av_info(struct av_info*);
extern size_t retro_serialize_size(void), retro_get_memory_size(unsigned);
extern void *retro_get_memory_data(unsigned);
extern bool retro_serialize(void*,size_t), retro_unserialize(const void*,size_t);

// Keep symbol resolution local to one core, including after a console switch.
static void *library, *rom_data;
static struct {
    __typeof__(&retro_get_system_info) get_system_info;
    __typeof__(&retro_set_environment) set_environment;
    __typeof__(&retro_set_video_refresh) set_video_refresh;
    __typeof__(&retro_set_audio_sample) set_audio_sample;
    __typeof__(&retro_set_audio_sample_batch) set_audio_sample_batch;
    __typeof__(&retro_set_input_poll) set_input_poll;
    __typeof__(&retro_set_input_state) set_input_state;
    __typeof__(&retro_init) init;
    __typeof__(&retro_deinit) deinit;
    __typeof__(&retro_unload_game) unload_game;
    __typeof__(&retro_run) run;
    __typeof__(&retro_set_controller_port_device) set_controller_port_device;
    __typeof__(&retro_load_game) load_game;
    __typeof__(&retro_get_system_av_info) get_system_av_info;
    __typeof__(&retro_serialize_size) serialize_size;
    __typeof__(&retro_get_memory_size) get_memory_size;
    __typeof__(&retro_get_memory_data) get_memory_data;
    __typeof__(&retro_serialize) serialize;
    __typeof__(&retro_unserialize) unserialize;
} api;
static void release_library(void) {
    free(rom_data); rom_data=NULL;
    if (library) dlclose(library);
    library=NULL; memset(&api,0,sizeof(api));
}
static bool bind_core(unsigned console) {
    static const char *names[]={"libretro.so","libfceum.so","libsnes9.so"};
    if (console>=3) return false;
    library=dlopen(names[console],RTLD_NOW|RTLD_LOCAL);
    if (!library) return false;
#define BIND(field) if (!(api.field=dlsym(library,"retro_" #field))) { release_library(); return false; }
    BIND(get_system_info)
    BIND(set_environment)
    BIND(set_video_refresh)
    BIND(set_audio_sample)
    BIND(set_audio_sample_batch)
    BIND(set_input_poll)
    BIND(set_input_state)
    BIND(init)
    BIND(deinit)
    BIND(unload_game)
    BIND(run)
    BIND(set_controller_port_device)
    BIND(load_game)
    BIND(get_system_av_info)
    BIND(serialize_size)
    BIND(get_memory_size)
    BIND(get_memory_data)
    BIND(serialize)
    BIND(unserialize)
#undef BIND
    return true;
}
static bool nintendo;
// Accessed only from the session's emulation thread.
static ANativeWindow *window;
static char *rom_path;
static char *directory;
static int format;
static int width, height, pads[2];
static bool loaded, present;
static int16_t pcm[8192];
static size_t samples;

static bool environment(unsigned cmd, void *data) {
    switch (cmd) {
        case 3: *(bool*)data=true; return true; // GET_CAN_DUPE
        case 9: case 30: case 31: *(const char**)data=directory; return true;
        case 10:
            if (*(unsigned*)data>2) return false;
            format=*(int*)data; return true;
        default: return false;
    }
}
static void video(const void *src,unsigned w,unsigned h,size_t pitch) {
    if (!present || !window || !src || !w || !h) return;
    if (w>4096 || h>4096 || pitch<w*(format==1?4u:2u) || pitch>1048576u) return;
    if ((int)w!=width || (int)h!=height) {
        if (ANativeWindow_setBuffersGeometry(window,w,h,WINDOW_FORMAT_RGB_565)!=0) return;
        width=w; height=h;
    }
    ANativeWindow_Buffer buf;
    if (ANativeWindow_lock(window,&buf,NULL)!=0) return;
    if (buf.format==WINDOW_FORMAT_RGB_565 && buf.width>=(int)w && buf.height>=(int)h) {
        for (unsigned y=0;y<h;y++) {
            const uint8_t *row=(const uint8_t*)src+y*pitch;
            uint16_t *dst=(uint16_t*)buf.bits+y*buf.stride;
            if (format==2) memcpy(dst,row,w*2);
            else for (unsigned x=0;x<w;x++) {
                if (format==1) {
                    uint32_t v=((const uint32_t*)row)[x];
                    dst[x]=((v>>8)&0xf800)|((v>>5)&0x07e0)|((v>>3)&0x001f);
                } else {
                    uint16_t v=((const uint16_t*)row)[x];
                    dst[x]=((v&0x7fe0)<<1)|(v&31)|((v>>4)&32);
                }
            }
        }
    }
    ANativeWindow_unlockAndPost(window);
}
static size_t audio_batch(const int16_t *src,size_t frames) {
    if (!src || !frames) return 0;
    size_t max=(sizeof(pcm)/sizeof(*pcm)-samples)/2;
    size_t take=frames<max?frames:max;
    memcpy(pcm+samples,src,take*2*sizeof(*pcm)); samples+=take*2;
    return frames;
}
static void audio_sample(int16_t l,int16_t r) { int16_t data[]={l,r}; audio_batch(data,1); }
static void poll(void) {}
static int16_t input(unsigned port,unsigned device,unsigned index,unsigned id) {
    static const int genesis[]={5,4,11,7,0,1,2,3,6,9,8,10};
    static const int snes[]={5,9,11,7,0,1,2,3,4,8,6,10}; // B,Y,Select,Start,U,D,L,R,A,X,L,R
    const int *bit=nintendo?snes:genesis;
    return port<2 && device==1 && index==0 && id<12 ? (pads[port]>>bit[id])&1 : 0;
}
#define JNI(name) Java_com_shahsara_segaclub_SegaCore_##name
JNIEXPORT jdoubleArray JNICALL JNI(open)(JNIEnv *e,jobject self,jstring filename,jstring path,jint console,jbyteArray bytes) {
    if (loaded || !filename || !path || !bytes) return NULL;
    jsize input_size=(*e)->GetArrayLength(e,bytes);
    if (input_size<=0 || input_size>16*1024*1024) return NULL;
    const char *s=(*e)->GetStringUTFChars(e,path,NULL);
    if (!s) return NULL;
    directory=strdup(s);
    (*e)->ReleaseStringUTFChars(e,path,s);
    s=(*e)->GetStringUTFChars(e,filename,NULL);
    if (!s) { free(directory); return NULL; }
    rom_path=strdup(s);
    (*e)->ReleaseStringUTFChars(e,filename,s);
    if (!rom_path || !directory) { free(rom_path); free(directory); return NULL; }
    if (!bind_core(console)) { free(rom_path); free(directory); return NULL; }
    nintendo=console!=0;
    struct system_info sys={0};
    api.get_system_info(&sys);
    size_t rom_size=0;
    if (!sys.fullpath) {
        rom_size=(size_t)input_size;
        rom_data=malloc(rom_size);
        if (!rom_data) { release_library(); free(rom_path); free(directory); return NULL; }
        (*e)->GetByteArrayRegion(e,bytes,0,rom_size,rom_data);
        if ((*e)->ExceptionCheck(e)) { release_library(); free(rom_path); free(directory); return NULL; }
    }
    format=0; pads[0]=pads[1]=0; present=false;
    api.set_environment(environment); api.set_video_refresh(video);
    api.set_audio_sample(audio_sample); api.set_audio_sample_batch(audio_batch);
    api.set_input_poll(poll); api.set_input_state(input); api.init();
    struct game_info game={rom_path,rom_data,rom_size,NULL};
    loaded=api.load_game(&game);
    if (!loaded) { api.deinit(); release_library(); free(rom_path); free(directory); return NULL; }
    // Genesis Plus GX's MD six-button joypad (libretro joypad subclass 1).
    const unsigned pad=nintendo ? 1u : ((2u<<8)|1u);
    api.set_controller_port_device(0,pad); api.set_controller_port_device(1,pad);
    struct av_info info; api.get_system_av_info(&info);
    double result[]={info.timing.fps,info.timing.sample_rate};
    jdoubleArray arr=(*e)->NewDoubleArray(e,2);
    if (arr) (*e)->SetDoubleArrayRegion(e,arr,0,2,result);
    return arr;
}
JNIEXPORT void JNICALL JNI(surface)(JNIEnv *e,jobject self,jobject s) {
    if (window) ANativeWindow_release(window);
    window=s?ANativeWindow_fromSurface(e,s):NULL; width=height=0;
}
JNIEXPORT jint JNICALL JNI(step)(JNIEnv *e,jobject self,jint a,jint b,jshortArray sound) {
    if (!loaded) return 0;
    pads[0]=a; pads[1]=b; samples=0; present=(sound!=NULL); api.run();
    if (sound && samples<=(size_t)(*e)->GetArrayLength(e,sound))
        (*e)->SetShortArrayRegion(e,sound,0,samples,pcm);
    return (jint)samples;
}
JNIEXPORT jlong JNICALL JNI(checksum)(JNIEnv *e,jobject self) {
    if (!loaded) return -1;
    const uint8_t *p=api.get_memory_data(2);
    size_t size=api.get_memory_size(2);
    if (!p || !size) return -1;
    uint32_t h=2166136261u;
    for (size_t i=0;i<size;i++) h=(h^p[i])*16777619u;
    return h;
}
JNIEXPORT jbyteArray JNICALL JNI(save)(JNIEnv *e,jobject self) {
    if (!loaded) return NULL;
    size_t n=api.serialize_size();
    if (!n || n>4194304) return NULL;
    void *p=malloc(n); jbyteArray result=NULL;
    if (p && api.serialize(p,n)) {
        result=(*e)->NewByteArray(e,n);
        if (result) (*e)->SetByteArrayRegion(e,result,0,n,p);
    }
    free(p); return result;
}
JNIEXPORT jboolean JNICALL JNI(load)(JNIEnv *e,jobject self,jbyteArray state) {
    if (!loaded || !state) return false;
    jsize n=(*e)->GetArrayLength(e,state);
    if (n<=0 || n>4194304 || (size_t)n!=api.serialize_size()) return false;
    jbyte *p=(*e)->GetByteArrayElements(e,state,NULL);
    if (!p) return false;
    bool ok=api.unserialize(p,n);
    (*e)->ReleaseByteArrayElements(e,state,p,JNI_ABORT); return ok;
}
JNIEXPORT void JNICALL JNI(close)(JNIEnv *e,jobject self) {
    if (loaded) { api.unload_game(); api.deinit(); release_library(); free(rom_path); free(directory); loaded=false; }
    JNI(surface)(e,self,NULL);
}
