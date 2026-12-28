package com.pixelnest.pixelvr

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Phase 1 renderer: real 3D room, two eye cameras 64 mm apart,
 * lens-distortion pass, head tracking, recenter. OpenGL ES 3.0.
 */
class VrRenderer : GLSurfaceView.Renderer {

    // ---------- head state (written from sensor thread) ----------
    @Volatile private var headQuat = floatArrayOf(1f, 0f, 0f, 0f) // w,x,y,z sensor frame
    @Volatile private var haveHead = false
    @Volatile private var needAutoRecenter = true
    @Volatile private var recenterYaw = 0f
    @Volatile private var manualYaw = 0f
    @Volatile private var manualPitch = 0f
    @Volatile private var distortionOn = true

    fun setHeadQuaternion(q: FloatArray) {
        // q from SensorManager.getQuaternionFromVector is [w,x,y,z]
        val prev = headQuat
        var w = q[0]; var x = q[1]; var y = q[2]; var z = q[3]
        if (haveHead && (w * prev[0] + x * prev[1] + y * prev[2] + z * prev[3]) < 0f) {
            w = -w; x = -x; y = -y; z = -z
        }
        if (!haveHead) {
            headQuat = floatArrayOf(w, x, y, z)
        } else {
            // light smoothing: kills jitter, negligible lag
            val t = 0.55f
            val nw = prev[0] + (w - prev[0]) * t
            val nx = prev[1] + (x - prev[1]) * t
            val ny = prev[2] + (y - prev[2]) * t
            val nz = prev[3] + (z - prev[3]) * t
            val len = sqrt(nw * nw + nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
            headQuat = floatArrayOf(nw / len, nx / len, ny / len, nz / len)
        }
        haveHead = true
    }

    fun setHeadRotationMatrix(r9: FloatArray) {
        // 3x3 sensor rotation matrix -> quaternion
        val m00 = r9[0]; val m01 = r9[1]; val m02 = r9[2]
        val m10 = r9[3]; val m11 = r9[4]; val m12 = r9[5]
        val m20 = r9[6]; val m21 = r9[7]; val m22 = r9[8]
        val trace = m00 + m11 + m22
        val q: FloatArray = if (trace > 0f) {
            val s = sqrt(trace + 1f) * 2f
            floatArrayOf(0.25f * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            floatArrayOf((m21 - m12) / s, 0.25f * s, (m01 + m10) / s, (m02 + m20) / s)
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            floatArrayOf((m02 - m20) / s, (m01 + m10) / s, 0.25f * s, (m12 + m21) / s)
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            floatArrayOf((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25f * s)
        }
        setHeadQuaternion(q)
    }

    fun recenter() {
        needAutoRecenter = true
        manualYaw = 0f; manualPitch = 0f
    }

    fun addManualLook(dYaw: Float, dPitch: Float) {
        manualYaw += dYaw
        manualPitch = (manualPitch + dPitch).coerceIn(-1.2f, 1.2f)
    }

    fun toggleDistortion(): Boolean {
        distortionOn = !distortionOn
        return distortionOn
    }

    // ---------- GL state ----------
    private var width = 1
    private var height = 1
    private var roomProgram = 0
    private var quadProgram = 0
    private var vbo = 0
    private var vertexCount = 0
    private var fbo = 0
    private var fboTex = 0
    private var fboDepth = 0

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val mvp = FloatArray(16)
    private val tmpA = FloatArray(16)
    private val tmpB = FloatArray(16)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.02f, 0.02f, 0.04f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        roomProgram = buildProgram(ROOM_VERT, ROOM_FRAG)
        quadProgram = buildProgram(QUAD_VERT, QUAD_FRAG)

        val mesh = RoomMesh.build()
        vertexCount = mesh.size / 6
        val buf: FloatBuffer = ByteBuffer.allocateDirect(mesh.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(mesh); buf.position(0)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vbo = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(2); height = h.coerceAtLeast(2)
        createFbo(width, height)
    }

    private fun createFbo(w: Int, h: Int) {
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            GLES30.glDeleteTextures(1, intArrayOf(fboTex), 0)
            GLES30.glDeleteRenderbuffers(1, intArrayOf(fboDepth), 0)
        }
        val tex = IntArray(1); GLES30.glGenTextures(1, tex, 0); fboTex = tex[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)

        val rb = IntArray(1); GLES30.glGenRenderbuffers(1, rb, 0); fboDepth = rb[0]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, fboDepth)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)

        val fb = IntArray(1); GLES30.glGenFramebuffers(1, fb, 0); fbo = fb[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, fboTex, 0)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
            GLES30.GL_RENDERBUFFER, fboDepth)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    /**
     * Head orientation in room coords.
     * Sensor frame is ENU (x east, y north, z up); room is x right, y up, z toward viewer.
     * Phone landscape in the box: camera right = -deviceY, up = deviceX, back = deviceZ.
     */
    private fun headMatrix(out: FloatArray) {
        val q = headQuat
        val w = q[0]; val x = q[1]; val y = q[2]; val z = q[3]
        // sensor rotation matrix (column-major for OpenGL)
        val r = FloatArray(16)
        r[0] = 1 - 2 * (y * y + z * z); r[1] = 2 * (x * y + z * w); r[2] = 2 * (x * z - y * w); r[3] = 0f
        r[4] = 2 * (x * y - z * w); r[5] = 1 - 2 * (x * x + z * z); r[6] = 2 * (y * z + x * w); r[7] = 0f
        r[8] = 2 * (x * z + y * w); r[9] = 2 * (y * z - x * w); r[10] = 1 - 2 * (x * x + y * y); r[11] = 0f
        r[15] = 1f
        // ENU -> room: roomX = east, roomY = up(z), roomZ = -north(y)
        val c = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 0f, -1f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f
        )
        // camera axes in device coords: right=-Y, up=X, back=Z (columns)
        val d = floatArrayOf(
            0f, 1f, 0f, 0f,
            -1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
        Matrix.multiplyMM(tmpA, 0, c, 0, r, 0)
        Matrix.multiplyMM(out, 0, tmpA, 0, d, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        // ---- head orientation + recenter ----
        val head = FloatArray(16)
        if (haveHead) headMatrix(head) else Matrix.setIdentityM(head, 0)

        if (needAutoRecenter && haveHead) {
            // forward = head * (0,0,-1) = -(third column)
            val fx = -head[8]; val fz = -head[10]
            recenterYaw = atan2(fx, -fz)
            needAutoRecenter = false
        }
        val yawM = FloatArray(16); Matrix.setRotateM(yawM, 0,
            Math.toDegrees((recenterYaw + manualYaw).toDouble()).toFloat(), 0f, 1f, 0f)
        val pitchM = FloatArray(16); Matrix.setRotateM(pitchM, 0,
            Math.toDegrees(manualPitch.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.multiplyMM(tmpA, 0, yawM, 0, pitchM, 0)
        Matrix.multiplyMM(tmpB, 0, tmpA, 0, head, 0)
        System.arraycopy(tmpB, 0, head, 0, 16)

        // ---- render both eyes into FBO ----
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val eyeW = width / 2
        val aspect = eyeW.toFloat() / height.toFloat()
        Matrix.perspectiveM(proj, 0, 88f, aspect, 0.08f, 60f)

        drawEye(head, -0.032f, 0, eyeW)          // left eye, IPD 64 mm
        drawEye(head, 0.032f, eyeW, width - eyeW) // right eye

        // ---- distortion pass to screen ----
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(quadProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(quadProgram, "uTex"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(quadProgram, "uDistort"),
            if (distortionOn) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(quadProgram, "uAspect"), aspect)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    private fun drawEye(head: FloatArray, eyeOffsetX: Float, vpX: Int, vpW: Int) {
        GLES30.glViewport(vpX, 0, vpW, height)
        // view = T(-eye) * head^T, eye height 1.6 m in room
        val inv = FloatArray(16)
        Matrix.transposeM(inv, 0, head, 0)
        // eye offset is in head space, height in room space
        val headEye = FloatArray(16)
        Matrix.setIdentityM(headEye, 0)
        Matrix.translateM(headEye, 0, -eyeOffsetX, 0f, 0f)
        Matrix.multiplyMM(tmpA, 0, headEye, 0, inv, 0)
        val roomT = FloatArray(16)
        Matrix.setIdentityM(roomT, 0)
        Matrix.translateM(roomT, 0, 0f, -1.6f, 0f)
        Matrix.multiplyMM(view, 0, tmpA, 0, roomT, 0)

        Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)

        GLES30.glUseProgram(roomProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(roomProgram, "uMVP"), 1, false, mvp, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        val posLoc = GLES30.glGetAttribLocation(roomProgram, "aPos")
        val colLoc = GLES30.glGetAttribLocation(roomProgram, "aColor")
        GLES30.glEnableVertexAttribArray(posLoc)
        GLES30.glVertexAttribPointer(posLoc, 3, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(colLoc)
        GLES30.glVertexAttribPointer(colLoc, 3, GLES30.GL_FLOAT, false, 24, 12)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glDisableVertexAttribArray(posLoc)
        GLES30.glDisableVertexAttribArray(colLoc)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    private fun buildProgram(vert: String, frag: String): Int {
        fun shader(type: Int, src: String): Int {
            val s = GLES30.glCreateShader(type)
            GLES30.glShaderSource(s, src)
            GLES30.glCompileShader(s)
            val ok = IntArray(1)
            GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) throw RuntimeException("Shader compile failed: " +
                GLES30.glGetShaderInfoLog(s))
            return s
        }
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, shader(GLES30.GL_VERTEX_SHADER, vert))
        GLES30.glAttachShader(p, shader(GLES30.GL_FRAGMENT_SHADER, frag))
        GLES30.glLinkProgram(p)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) throw RuntimeException("Program link failed: " +
            GLES30.glGetProgramInfoLog(p))
        return p
    }

    companion object {
        private const val ROOM_VERT = """#version 300 es
layout(location=0) in vec3 aPos;
layout(location=1) in vec3 aColor;
uniform mat4 uMVP;
out vec3 vColor;
out float vDepth;
void main(){
  vec4 p = uMVP * vec4(aPos, 1.0);
  gl_Position = p;
  vColor = aColor;
  vDepth = p.w;
}"""
        private const val ROOM_FRAG = """#version 300 es
precision mediump float;
in vec3 vColor;
in float vDepth;
out vec4 fragColor;
void main(){
  float fog = clamp((vDepth - 6.0) / 14.0, 0.0, 0.45);
  vec3 c = mix(vColor, vec3(0.75, 0.82, 0.88), fog);
  fragColor = vec4(c, 1.0);
}"""
        private const val QUAD_VERT = """#version 300 es
out vec2 vUv;
void main(){
  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
  vUv = p;
  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}"""
        private const val QUAD_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform float uDistort;
uniform float uAspect;
out vec4 fragColor;
void main(){
  vec2 uv = vUv;
  if (uDistort > 0.5) {
    float eye = step(0.5, uv.x);
    vec2 center = vec2(0.25 + 0.5 * eye, 0.5);
    vec2 p = (uv - center) * vec2(4.0, 2.0);   // -1..1 in eye half
    p.x *= uAspect;
    float r2 = dot(p, p);
    float scale = (1.0 + 0.20 * r2 + 0.10 * r2 * r2) / 1.18;
    vec2 q = p * scale;
    q.x /= uAspect;
    uv = center + q * vec2(0.25, 0.5);
    vec2 local = (uv - center) * vec2(4.0, 2.0);
    if (abs(local.x) > 1.0 || abs(local.y) > 1.0) {
      fragColor = vec4(0.0, 0.0, 0.0, 1.0);
      return;
    }
  }
  fragColor = texture(uTex, uv);
}"""
    }
}
