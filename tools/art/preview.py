"""Tiny offscreen viewer used while building the models (needs moderngl + EGL)."""
import moderngl
import numpy as np
from PIL import Image

VS = """#version 330
in vec3 p; in vec3 n; in vec3 c; uniform mat4 vp; out vec3 N; out vec3 C; out vec3 P;
void main(){ N=n; C=c; P=p; gl_Position=vp*vec4(p,1.0);} """
FS = """#version 330
in vec3 N; in vec3 C; in vec3 P; out vec4 o; uniform vec3 eye;
void main(){ vec3 n=normalize(N); vec3 v=normalize(eye-P); if(dot(n,v)<0.0) n=-n;
 vec3 a=C*C; float k=max(dot(n,normalize(vec3(0.5,0.8,0.6))),0.0); float k2=max(dot(n,normalize(vec3(-0.7,0.5,-0.3))),0.0);
 float h=n.y*0.5+0.5; vec3 l=vec3(1.0,0.96,0.9)*k*1.1+vec3(0.6,0.7,0.9)*k2*0.5+mix(vec3(0.12,0.16,0.10),vec3(0.35,0.42,0.55),h);
 float r=pow(1.0-max(dot(n,v),0.0),3.0); o=vec4(sqrt(a*l+vec3(0.5,0.6,0.7)*r*0.25),1.0);} """
_ctx = None


def look(eye, at, up=(0, 1, 0)):
    eye, at = np.array(eye, float), np.array(at, float)
    f = at - eye
    f /= np.linalg.norm(f)
    s = np.cross(f, up)
    s /= np.linalg.norm(s)
    u = np.cross(s, f)
    m = np.eye(4)
    m[0, :3], m[1, :3], m[2, :3] = s, u, -f
    m[:3, 3] = -m[:3, :3] @ eye
    return m


def persp(fov, asp, n=0.05, f=100.0):
    t = 1 / np.tan(np.radians(fov) / 2)
    m = np.zeros((4, 4))
    m[0, 0], m[1, 1], m[2, 2], m[2, 3], m[3, 2] = t / asp, t, (f + n) / (n - f), 2 * f * n / (n - f), -1
    return m


def render(meshes, views, size=(520, 900), bg=(0.16, 0.2, 0.19), fov=30):
    """meshes: list of (V, F, N, C) ; views: list of (eye, at). Returns a strip image."""
    global _ctx
    if _ctx is None:
        _ctx = moderngl.create_standalone_context(backend="egl")
    ctx = _ctx
    prog = ctx.program(vertex_shader=VS, fragment_shader=FS)
    out = []
    vaos = []
    for V, F, N, C in meshes:
        C = np.broadcast_to(np.asarray(C, float), V.shape)
        d = np.hstack([V, N, C]).astype("f4")
        vaos.append(ctx.vertex_array(prog, [(ctx.buffer(d.tobytes()), "3f 3f 3f", "p", "n", "c")],
                                     ctx.buffer(np.asarray(F, "i4").tobytes())))
    ms = ctx.framebuffer([ctx.renderbuffer(size, 4, samples=4)], ctx.depth_renderbuffer(size, samples=4))
    fb = ctx.framebuffer([ctx.renderbuffer(size, 4)])
    ctx.enable(moderngl.DEPTH_TEST)
    for eye, at in views:
        ms.use()
        ctx.clear(*bg)
        prog["vp"].write((persp(fov, size[0] / size[1]) @ look(eye, at)).T.astype("f4").tobytes())
        prog["eye"].value = tuple(float(x) for x in eye)
        for a in vaos:
            a.render()
        ctx.copy_framebuffer(fb, ms)
        out.append(Image.frombytes("RGB", size, fb.read(components=3)).transpose(Image.FLIP_TOP_BOTTOM))
    w = Image.new("RGB", (size[0] * len(out), size[1]))
    for i, im in enumerate(out):
        w.paste(im, (i * size[0], 0))
    return w


def normals(V, F):
    n = np.zeros_like(V)
    a, b, c = V[F[:, 0]], V[F[:, 1]], V[F[:, 2]]
    fn = np.cross(b - a, c - a)
    for i in range(3):
        np.add.at(n, F[:, i], fn)
    return n / np.maximum(1e-12, np.linalg.norm(n, axis=1, keepdims=True))
