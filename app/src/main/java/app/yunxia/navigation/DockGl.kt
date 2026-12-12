package app.yunxia.navigation

import android.graphics.SurfaceTexture
import android.opengl.EGL14.*
import android.opengl.GLES30.*
import android.opengl.GLUtils

/** One context, program and static texture, confined to the dock's render thread. */
internal class DockGl {
    private var display = EGL_NO_DISPLAY
    private var context = EGL_NO_CONTEXT
    private var window = EGL_NO_SURFACE
    private var program = 0
    private var scene: DockScene? = null
    private var center = 0
    private var halfSize = 0
    private var velocity = 0

    fun open(surface: SurfaceTexture, fragment: String) {
        display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
        check(display != EGL_NO_DISPLAY && eglInitialize(display, null, 0, null, 0))
        val attrs = intArrayOf(
            EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE,
        )
        val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val count = IntArray(1)
        check(eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val config = checkNotNull(configs[0])
        context = eglCreateContext(display, config, EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        check(context != EGL_NO_CONTEXT)
        window = eglCreateWindowSurface(display, config, surface, intArrayOf(EGL_NONE), 0)
        check(window != EGL_NO_SURFACE && eglMakeCurrent(display, window, window, context))

        program = glCreateProgram()
        attach(GL_VERTEX_SHADER, Vertex)
        attach(GL_FRAGMENT_SHADER, fragment)
        glLinkProgram(program)
        val status = IntArray(1)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] == GL_TRUE) { glGetProgramInfoLog(program) }
        glUseProgram(program)
        center = location("u_center")
        halfSize = location("u_halfSize")
        velocity = location("u_vel")
        val texture = IntArray(1)
        glGenTextures(1, texture, 0)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, texture[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glUniform1i(location("u_tex"), 0)
    }

    private fun location(name: String) = glGetUniformLocation(program, name).also { check(it >= 0) { name } }

    private fun attach(type: Int, code: String) {
        val id = glCreateShader(type)
        glShaderSource(id, code)
        glCompileShader(id)
        val status = IntArray(1)
        glGetShaderiv(id, GL_COMPILE_STATUS, status, 0)
        check(status[0] == GL_TRUE) { glGetShaderInfoLog(id) }
        glAttachShader(program, id)
        glDeleteShader(id)
    }

    fun render(backdrop: DockScene, lens: LensFrame) {
        val bitmap = backdrop.bitmap
        val scale = backdrop.scale
        if (scene !== backdrop) {
            glViewport(0, 0, bitmap.width, bitmap.height)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
            glUniform2f(location("u_res"), bitmap.width.toFloat(), bitmap.height.toFloat())
            glUniform1f(location("u_scale"), scale)
            glUniform1f(location("u_dark"), if (backdrop.dark) 1f else 0f)
            check(glGetError() == GL_NO_ERROR) { "Dock texture unavailable" }
            scene = backdrop
        }
        glUniform2f(center, backdrop.lensX(lens.position), bitmap.height * .5f)
        glUniform2f(halfSize, lens.halfWidth * scale, lens.halfHeight * scale)
        glUniform1f(velocity, lens.velocity)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        check(eglSwapBuffers(display, window)) { "Dock surface lost" }
    }

    fun close() {
        if (display == EGL_NO_DISPLAY) return
        // The context is not shared. Destroying it also frees any partially compiled shaders.
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)
        if (window != EGL_NO_SURFACE) eglDestroySurface(display, window)
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context)
        eglTerminate(display)
        eglReleaseThread()
        display = EGL_NO_DISPLAY
        scene = null
    }

    private companion object {
        const val Vertex = """#version 300 es
            const vec2 POS[3] = vec2[3](vec2(-1.0, -1.0), vec2(3.0, -1.0), vec2(-1.0, 3.0));
            out vec2 v_uv;
            void main() {
                vec2 p = POS[gl_VertexID];
                v_uv = p * 0.5 + 0.5;
                gl_Position = vec4(p, 0.0, 1.0);
            }
        """
    }
}
