/* Software GLES2 behind android.opengl.GLES20, so the real renderer can run on a
 * desktop JVM (Mesa llvmpipe, no display) and its frames can be checked.
 * Build: see tools/verify/run.sh */
#include <jni.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES2/gl2.h>
#include <GLES2/gl2ext.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>

#define F(ret, name) JNIEXPORT ret JNICALL Java_android_opengl_GLES20_##name

static void *buf(JNIEnv *e, jobject b) { return b ? (*e)->GetDirectBufferAddress(e, b) : NULL; }

static int skip;   /* nonzero: draw nothing, so a slow machine can still play in real time */
static EGLDisplay dpy; static EGLContext ctx; static EGLSurface surf;

JNIEXPORT jboolean JNICALL Java_android_opengl_GLES20_harnessInit(JNIEnv *e, jclass c, jint w, jint h) {
    PFNEGLGETPLATFORMDISPLAYEXTPROC gpd = (PFNEGLGETPLATFORMDISPLAYEXTPROC) eglGetProcAddress("eglGetPlatformDisplayEXT");
    dpy = gpd ? gpd(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, NULL) : eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (!eglInitialize(dpy, NULL, NULL)) { fprintf(stderr, "eglInitialize failed\n"); return JNI_FALSE; }
    eglBindAPI(EGL_OPENGL_ES_API);
    EGLint attr[] = {EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_DEPTH_SIZE, 24, EGL_STENCIL_SIZE, 8, EGL_NONE};
    EGLConfig cfg; EGLint n = 0;
    if (!eglChooseConfig(dpy, attr, &cfg, 1, &n) || n < 1) { fprintf(stderr, "no config\n"); return JNI_FALSE; }
    EGLint pb[] = {EGL_WIDTH, w, EGL_HEIGHT, h, EGL_NONE};
    surf = eglCreatePbufferSurface(dpy, cfg, pb);
    EGLint ca[] = {EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE};
    ctx = eglCreateContext(dpy, cfg, EGL_NO_CONTEXT, ca);
    if (ctx == EGL_NO_CONTEXT || !eglMakeCurrent(dpy, surf, surf, ctx)) { fprintf(stderr, "ctx failed %x\n", eglGetError()); return JNI_FALSE; }
    return JNI_TRUE;
}

F(void, glActiveTexture)(JNIEnv *e, jclass c, jint t) { glActiveTexture(t); }
F(void, glAttachShader)(JNIEnv *e, jclass c, jint p, jint s) { glAttachShader(p, s); }
F(void, glBindAttribLocation)(JNIEnv *e, jclass c, jint p, jint i, jstring n) {
    const char *s = (*e)->GetStringUTFChars(e, n, 0); glBindAttribLocation(p, i, s); (*e)->ReleaseStringUTFChars(e, n, s); }
F(void, glBindBuffer)(JNIEnv *e, jclass c, jint t, jint b) { glBindBuffer(t, b); }
F(void, glBindFramebuffer)(JNIEnv *e, jclass c, jint t, jint b) { glBindFramebuffer(t, b); }
F(void, glBindRenderbuffer)(JNIEnv *e, jclass c, jint t, jint b) { glBindRenderbuffer(t, b); }
F(void, glBindTexture)(JNIEnv *e, jclass c, jint t, jint b) { glBindTexture(t, b); }
F(void, glBlendFunc)(JNIEnv *e, jclass c, jint a, jint b) { glBlendFunc(a, b); }
F(void, glBlendFuncSeparate)(JNIEnv *e, jclass c, jint a, jint b, jint x, jint y) { glBlendFuncSeparate(a, b, x, y); }
F(void, glBufferData)(JNIEnv *e, jclass c, jint t, jint n, jobject b, jint u) { glBufferData(t, n, buf(e, b), u); }
F(void, glBufferSubData)(JNIEnv *e, jclass c, jint t, jint o, jint n, jobject b) { glBufferSubData(t, o, n, buf(e, b)); }
F(jint, glCheckFramebufferStatus)(JNIEnv *e, jclass c, jint t) { return glCheckFramebufferStatus(t); }
F(void, glClear)(JNIEnv *e, jclass c, jint m) { if (!skip) glClear(m); }
F(void, glClearColor)(JNIEnv *e, jclass c, jfloat r, jfloat g, jfloat b, jfloat a) { glClearColor(r, g, b, a); }
F(void, glClearStencil)(JNIEnv *e, jclass c, jint s) { glClearStencil(s); }
F(void, glColorMask)(JNIEnv *e, jclass c, jboolean r, jboolean g, jboolean b, jboolean a) { glColorMask(r, g, b, a); }
F(void, glCompileShader)(JNIEnv *e, jclass c, jint s) { glCompileShader(s); }
F(jint, glCreateProgram)(JNIEnv *e, jclass c) { return glCreateProgram(); }
F(jint, glCreateShader)(JNIEnv *e, jclass c, jint t) { return glCreateShader(t); }
F(void, glCullFace)(JNIEnv *e, jclass c, jint m) { glCullFace(m); }
F(void, glDeleteProgram)(JNIEnv *e, jclass c, jint p) { glDeleteProgram(p); }
F(void, glDeleteShader)(JNIEnv *e, jclass c, jint s) { glDeleteShader(s); }
F(void, glDepthFunc)(JNIEnv *e, jclass c, jint m) { glDepthFunc(m); }
F(void, glDepthMask)(JNIEnv *e, jclass c, jboolean b) { glDepthMask(b); }
F(void, glDisable)(JNIEnv *e, jclass c, jint m) { glDisable(m); }
F(void, glDisableVertexAttribArray)(JNIEnv *e, jclass c, jint i) { glDisableVertexAttribArray(i); }
F(void, glDrawArrays)(JNIEnv *e, jclass c, jint m, jint f, jint n) { if (!skip) glDrawArrays(m, f, n); }
F(void, glDrawElements__IIII)(JNIEnv *e, jclass c, jint m, jint n, jint t, jint o) { if (!skip) glDrawElements(m, n, t, (void *)(size_t) o); }
F(void, glDrawElements__IIILjava_nio_Buffer_2)(JNIEnv *e, jclass c, jint m, jint n, jint t, jobject b) { if (!skip) glDrawElements(m, n, t, buf(e, b)); }
F(void, glEnable)(JNIEnv *e, jclass c, jint m) { glEnable(m); }
F(void, glEnableVertexAttribArray)(JNIEnv *e, jclass c, jint i) { glEnableVertexAttribArray(i); }
F(void, glFinish)(JNIEnv *e, jclass c) { glFinish(); }
F(void, glFramebufferRenderbuffer)(JNIEnv *e, jclass c, jint t, jint a, jint r, jint b) { glFramebufferRenderbuffer(t, a, r, b); }
F(void, glFramebufferTexture2D)(JNIEnv *e, jclass c, jint t, jint a, jint x, jint b, jint l) { glFramebufferTexture2D(t, a, x, b, l); }
F(void, glFrontFace)(JNIEnv *e, jclass c, jint m) { glFrontFace(m); }
F(void, glGenerateMipmap)(JNIEnv *e, jclass c, jint t) { glGenerateMipmap(t); }
#define GEN(name) F(void, name)(JNIEnv *e, jclass c, jint n, jintArray a, jint o) { \
    GLuint t[64]; if (n > 64) return; name(n, t); (*e)->SetIntArrayRegion(e, a, o, n, (jint *) t); }
GEN(glGenBuffers) GEN(glGenTextures) GEN(glGenFramebuffers) GEN(glGenRenderbuffers)
#define DEL(name) F(void, name)(JNIEnv *e, jclass c, jint n, jintArray a, jint o) { \
    GLuint t[64]; if (n > 64) return; (*e)->GetIntArrayRegion(e, a, o, n, (jint *) t); name(n, t); }
DEL(glDeleteBuffers) DEL(glDeleteTextures) DEL(glDeleteFramebuffers) DEL(glDeleteRenderbuffers)
F(jint, glGetAttribLocation)(JNIEnv *e, jclass c, jint p, jstring n) {
    const char *s = (*e)->GetStringUTFChars(e, n, 0); jint r = glGetAttribLocation(p, s); (*e)->ReleaseStringUTFChars(e, n, s); return r; }
F(jint, glGetUniformLocation)(JNIEnv *e, jclass c, jint p, jstring n) {
    const char *s = (*e)->GetStringUTFChars(e, n, 0); jint r = glGetUniformLocation(p, s); (*e)->ReleaseStringUTFChars(e, n, s); return r; }
F(jint, glGetError)(JNIEnv *e, jclass c) { return glGetError(); }
F(void, glGetIntegerv)(JNIEnv *e, jclass c, jint k, jintArray a, jint o) { GLint v[16] = {0}; glGetIntegerv(k, v);
    (*e)->SetIntArrayRegion(e, a, o, 1, v); }
F(void, glGetProgramiv)(JNIEnv *e, jclass c, jint p, jint k, jintArray a, jint o) { GLint v; glGetProgramiv(p, k, &v); (*e)->SetIntArrayRegion(e, a, o, 1, &v); }
F(void, glGetShaderiv)(JNIEnv *e, jclass c, jint p, jint k, jintArray a, jint o) { GLint v; glGetShaderiv(p, k, &v); (*e)->SetIntArrayRegion(e, a, o, 1, &v); }
F(jstring, glGetProgramInfoLog)(JNIEnv *e, jclass c, jint p) { static char b[8192]; b[0] = 0; glGetProgramInfoLog(p, 8191, 0, b); return (*e)->NewStringUTF(e, b); }
F(jstring, glGetShaderInfoLog)(JNIEnv *e, jclass c, jint p) { static char b[8192]; b[0] = 0; glGetShaderInfoLog(p, 8191, 0, b); return (*e)->NewStringUTF(e, b); }
F(jstring, glGetString)(JNIEnv *e, jclass c, jint k) { const char *s = (const char *) glGetString(k); return (*e)->NewStringUTF(e, s ? s : ""); }
F(void, glLinkProgram)(JNIEnv *e, jclass c, jint p) { glLinkProgram(p); }
F(void, glPixelStorei)(JNIEnv *e, jclass c, jint k, jint v) { glPixelStorei(k, v); }
F(void, glPolygonOffset)(JNIEnv *e, jclass c, jfloat a, jfloat b) { glPolygonOffset(a, b); }
F(void, glReadPixels)(JNIEnv *e, jclass c, jint x, jint y, jint w, jint h, jint f, jint t, jobject b) { glReadPixels(x, y, w, h, f, t, buf(e, b)); }
F(void, glRenderbufferStorage)(JNIEnv *e, jclass c, jint t, jint f, jint w, jint h) { glRenderbufferStorage(t, f, w, h); }
F(void, glScissor)(JNIEnv *e, jclass c, jint x, jint y, jint w, jint h) { glScissor(x, y, w, h); }
F(void, glShaderSource)(JNIEnv *e, jclass c, jint p, jstring n) {
    const char *s = (*e)->GetStringUTFChars(e, n, 0); glShaderSource(p, 1, &s, NULL); (*e)->ReleaseStringUTFChars(e, n, s); }
F(void, glStencilFunc)(JNIEnv *e, jclass c, jint f, jint r, jint m) { glStencilFunc(f, r, m); }
F(void, glStencilMask)(JNIEnv *e, jclass c, jint m) { glStencilMask(m); }
F(void, glStencilOp)(JNIEnv *e, jclass c, jint a, jint b, jint d) { glStencilOp(a, b, d); }
F(void, glTexImage2D)(JNIEnv *e, jclass c, jint t, jint l, jint i, jint w, jint h, jint b, jint f, jint y, jobject d) { glTexImage2D(t, l, i, w, h, b, f, y, buf(e, d)); }
F(void, glTexSubImage2D)(JNIEnv *e, jclass c, jint t, jint l, jint x, jint y0, jint w, jint h, jint f, jint y, jobject d) { glTexSubImage2D(t, l, x, y0, w, h, f, y, buf(e, d)); }
F(void, glTexParameteri)(JNIEnv *e, jclass c, jint t, jint k, jint v) { glTexParameteri(t, k, v); }
F(void, glTexParameterf)(JNIEnv *e, jclass c, jint t, jint k, jfloat v) { glTexParameterf(t, k, v); }
F(void, glUniform1f)(JNIEnv *e, jclass c, jint l, jfloat a) { glUniform1f(l, a); }
F(void, glUniform1i)(JNIEnv *e, jclass c, jint l, jint a) { glUniform1i(l, a); }
F(void, glUniform2f)(JNIEnv *e, jclass c, jint l, jfloat a, jfloat b) { glUniform2f(l, a, b); }
F(void, glUniform3f)(JNIEnv *e, jclass c, jint l, jfloat a, jfloat b, jfloat d) { glUniform3f(l, a, b, d); }
F(void, glUniform4f)(JNIEnv *e, jclass c, jint l, jfloat a, jfloat b, jfloat d, jfloat f) { glUniform4f(l, a, b, d, f); }
F(void, glUniform3fv)(JNIEnv *e, jclass c, jint l, jint n, jfloatArray a, jint o) {
    jfloat *p = (*e)->GetFloatArrayElements(e, a, 0); glUniform3fv(l, n, p + o); (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT); }
F(void, glUniform4fv)(JNIEnv *e, jclass c, jint l, jint n, jfloatArray a, jint o) {
    jfloat *p = (*e)->GetFloatArrayElements(e, a, 0); glUniform4fv(l, n, p + o); (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT); }
F(void, glUniformMatrix4fv)(JNIEnv *e, jclass c, jint l, jint n, jboolean t, jfloatArray a, jint o) {
    jfloat *p = (*e)->GetFloatArrayElements(e, a, 0); glUniformMatrix4fv(l, n, t, p + o); (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT); }
F(void, glUseProgram)(JNIEnv *e, jclass c, jint p) { glUseProgram(p); }
F(void, glVertexAttrib4f)(JNIEnv *e, jclass c, jint i, jfloat a, jfloat b, jfloat d, jfloat f) { glVertexAttrib4f(i, a, b, d, f); }
F(void, glVertexAttribPointer__IIIZII)(JNIEnv *e, jclass c, jint i, jint s, jint t, jboolean n, jint st, jint o) { glVertexAttribPointer(i, s, t, n, st, (void *)(size_t) o); }
/* client-side arrays: honour the buffer position like Android does */
F(void, vertexAttribPointerBuf)(JNIEnv *e, jclass c, jint i, jint s, jint t, jboolean n, jint st, jobject b, jint byteOff) {
    glVertexAttribPointer(i, s, t, n, st, (char *) buf(e, b) + byteOff); }
F(void, glViewport)(JNIEnv *e, jclass c, jint x, jint y, jint w, jint h) { glViewport(x, y, w, h); }
/* multisampled target for clean preview frames */
JNIEXPORT void JNICALL Java_android_opengl_GLES20_harnessSkip(JNIEnv *e, jclass c, jboolean on) { skip = on; }
