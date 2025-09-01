package org.example

import club.doki7.ffm.ptr.BytePtr
import club.doki7.ffm.ptr.FloatPtr
import club.doki7.ffm.ptr.IntPtr
import club.doki7.ffm.ptr.PointerPtr
import club.doki7.glfw.GLFW
import club.doki7.glfw.GLFWFunctionTypes
import club.doki7.glfw.GLFWLoader
import club.doki7.glfw.handle.GLFWwindow
import club.doki7.opengl.GL
import club.doki7.opengl.GLCompatibility
import kotlinx.coroutines.runBlocking
import org.apache.logging.log4j.LogManager
import java.lang.foreign.Arena
import java.lang.foreign.MemorySegment
import java.util.concurrent.TimeUnit
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.reflect.full.isSubclassOf
import kotlin.system.measureNanoTime


private val logger = LogManager.getLogger("Rendering")

private val arena = Arena.global()
class Multithreaded(
    private val world: World,
    var width: Int,
    var height: Int,
) {
    //    var errorCallback: GLFWErrorCallback? = null
    lateinit var keyCallback: GLFWFunctionTypes.IGLFWkeyfun
    lateinit var fsCallback: GLFWFunctionTypes.IGLFWframebuffersizefun
//    var debugProc: Callback? = null

    lateinit var window: GLFWwindow
    lateinit var glfw: GLFW
    lateinit var gl: GL
    var lock: Any = Any()
    var destroyed: Boolean = false

    fun run() {
        try {
            init()
            winProcLoop()

            synchronized(lock) {
                destroyed = true
                glfw.destroyWindow(window)
            }
//            if (debugProc != null) debugProc!!.free()
//            keyCallback!!.free()
//            fsCallback!!.free()
        } finally {
//            glfw.terminate()
//            glfw.setErrorCallback(null).free()
        }
    }

    fun init() {
        GLFWLoader.loadGLFWLibrary().use { libGLFW ->
            glfw = GLFWLoader.loadGLFW(libGLFW) ?: throw IllegalStateException("GLFW not found")

            if (glfw.init() != GLFW.TRUE) {
                throw RuntimeException("Failed to initialize GLFW");
            }

            glfw.windowHint(GLFW.CONTEXT_VERSION_MAJOR, 4)
            glfw.windowHint(GLFW.CONTEXT_VERSION_MINOR, 3)
            glfw.windowHint(GLFW.OPENGL_PROFILE, GLFW.OPENGL_CORE_PROFILE)
            glfw.windowHint(GLFW.VISIBLE, GLFW.FALSE)
            glfw.windowHint(GLFW.RESIZABLE, GLFW.FALSE)
            glfw.windowHint(GLFW.DECORATED, GLFW.FALSE)
            window = glfw.createWindow(
                1280,
                1024,
                BytePtr.allocateString(java.lang.foreign.Arena.global(), "LearnOpenGL"),
                null,
                null
            )!!

//            glfw.makeContextCurrent(window)
//            glfwSetErrorCallback(GLFWErrorCallback.createPrint(System.err).also { errorCallback = it })

            glfw.setKeyCallback(window, GLFWFunctionTypes.IGLFWkeyfun { p0, key, scancode, action, mods ->
                if (key == GLFW.KEY_ESCAPE && action == GLFW.RELEASE) {
                    glfw.setWindowShouldClose(
                        window,
                        GLFW.TRUE
                    )
                } else if (key == GLFW.KEY_A && action == GLFW.RELEASE) {
                    val allEntities = (0 until 10).map {
                        Entity()
                    }
                    runBlocking {
                        world.toBeExecutedInSimulationThread.send {
                            world.addAll(allEntities, setOf(PositionVelocity))
                            world.forEach<PositionVelocity> { entityId, component ->
                                if (allEntities.contains(entityId)) {
                                    component.position.initRandom()
                                    component.velocity.initRandom()
                                }
                            }
                        }
                    }
                } else if (key == GLFW.KEY_D && action == GLFW.RELEASE) {
                    val allEntities = (0..10).map { world.entities.keys.random() }
                    runBlocking {
                        world.toBeExecutedInSimulationThread.send {
                            world.removeAll(allEntities)
                        }
                    }
                }
            }.also { keyCallback = it })

            glfw.setFramebufferSizeCallback(window, object : GLFWFunctionTypes.IGLFWframebuffersizefun {
                override fun invoke(p0: MemorySegment, w: Int, h: Int) {
                    if (w > 0 && h > 0) {
                        width = w
                        height = h
                    }
                }
            }.also { fsCallback = it })

//        val vidmode = glfwGetVideoMode(glfwGetPrimaryMonitor())
//        GLFW.glfwSetWindowPos(window, (vidmode!!.width() - width) / 2, (vidmode.height() - height) / 2)

            Arena.ofConfined().use {
                val wPointer = IntPtr.allocate(Arena.ofAuto())
                val hPointer = IntPtr.allocate(Arena.ofAuto())
                glfw.getFramebufferSize(window, wPointer, hPointer)
                width = wPointer.read()
                height = hPointer.read()
            }
//            glfw.showWindow(window)

        }
    }

    enum class DataStrategy {
        Uniform, UBO, SSBO
    }

    //    @OptIn(ExperimentalAtomicApi::class)
//    fun renderLoop() {
//        glfw.makeContextCurrent(window)
//        gl = GLCompatibility { name ->
//            Arena.ofConfined().use { arena ->
//                glfw.getProcAddress(BytePtr.allocateString(arena, name))
//            }
//        }
//        gl.viewport(0, 0, 800, 600)
//        gl.clearColor(0.3f, 0.5f, 0.7f, 0.0f)
//        glfw.showWindow(window)
//        while (!destroyed) {
//            gl.clear(GL.COLOR_BUFFER_BIT)
//            synchronized(lock) {
//                if (!destroyed) {
//                    glfw.swapBuffers(window)
//                }
//            }
//        }
//    }
    @OptIn(ExperimentalAtomicApi::class)
    fun renderLoop() = runBlocking {
        glfw.makeContextCurrent(window)
        gl = GLCompatibility { name ->
            Arena.ofConfined().use { arena ->
                glfw.getProcAddress(BytePtr.allocateString(arena, name))
            }
        }
        gl.clearColor(0.3f, 0.5f, 0.7f, 0.0f)
        glfw.showWindow(window)

        var lastTime = java.lang.System.nanoTime()

        val vao = IntPtr.allocate(Arena.global())
        gl.genVertexArrays(1, vao)
        gl.bindVertexArray(vao.read())
        val dataStrategy = DataStrategy.SSBO
        val vertexShaderSource = """
            #version 430 core
            out vec4 vertexColor;

            layout(location = 0) uniform float positions[10000];
            struct PositionVelocity {
                vec2 position;
                vec2 velocity;
            };
            layout (std140, binding = 1) uniform PositionVelocities {
                PositionVelocity positionVelocities[10000];
            };
            layout(binding = 2, std430) readonly buffer _positionVelocitiesSSBO {
                PositionVelocity positionVelocitiesSSBO[];
            };

            void main()
            {
                float width = 1280;
                float height = 1024;
                ${
            when (dataStrategy) {
                DataStrategy.UBO -> "vec4 position = vec4(positionVelocities[gl_InstanceID].position, 0, 0);"
                DataStrategy.SSBO -> "vec4 position = vec4(positionVelocitiesSSBO[gl_InstanceID].position, 0, 0);"
                DataStrategy.Uniform -> "vec4 position = vec4(positions[gl_InstanceID*4], positions[(gl_InstanceID*4)+1], 0, 0);"
            }
        }
                float pixelSize = 10;
                float x = ((position.x/width) * 2) - 1;
                float y = ((position.y/height) * 2) - 1;
                float entityWidthHalf = pixelSize / width / 2;
                float entityHeightHalf = pixelSize / height / 2;

                vec3 aPos;
                if(gl_VertexID == 0) {
                    aPos.xy = vec2(x-entityWidthHalf, y-entityHeightHalf);
                } else if(gl_VertexID == 1) {
                    aPos.xy = vec2(x+entityWidthHalf, y-entityHeightHalf);
                } else if(gl_VertexID == 2) {
                    aPos.xy = vec2(x+entityWidthHalf, y+entityHeightHalf);
                } else if(gl_VertexID == 3) {
                    aPos.xy = vec2(x-entityWidthHalf, y+entityHeightHalf);
                }

                gl_Position = vec4(aPos, 1.0);
                vertexColor = vec4(0.5, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        val fragmentShaderSource = """
            #version 430 core
            out vec4 FragColor;
            in vec4 vertexColor;

            void main()
            {
                FragColor = vertexColor;
            }
        """.trimIndent()

        val vertexShader = gl.createShader(GL.VERTEX_SHADER)
        val vertexShaderSourcePointer = PointerPtr.allocateV(Arena.global(), BytePtr.allocateString(Arena.global(), vertexShaderSource))
        gl.shaderSource(vertexShader, 1, vertexShaderSourcePointer, null)
        gl.compileShader(vertexShader)

        val pSuccess = IntPtr.allocate(arena)
        val infoLog = BytePtr.allocate(arena, 512)
        gl.getShaderiv(vertexShader, GL.COMPILE_STATUS, pSuccess)

        if (pSuccess.read() == GL.FALSE) {
            gl.getShaderInfoLog(vertexShader, 521, null, infoLog)
            throw IllegalStateException("Cannot compile shader $infoLog")
        }
        val fragmentShader = gl.createShader(GL.FRAGMENT_SHADER)
        val fragmentShaderSourcePointer = PointerPtr.allocateV(Arena.global(), BytePtr.allocateString(Arena.global(), fragmentShaderSource))
        gl.shaderSource(fragmentShader, 1, fragmentShaderSourcePointer, null)
        gl.compileShader(fragmentShader)

        gl.getShaderiv(fragmentShader, GL.COMPILE_STATUS, pSuccess)
        if (pSuccess.read() == GL.FALSE) {
            gl.getShaderInfoLog(fragmentShader, 521, null, infoLog)
            throw IllegalStateException("Cannot compile shader $infoLog")
        }

        val program = gl.createProgram()

        gl.attachShader(program, vertexShader)
        gl.attachShader(program, fragmentShader)
        gl.linkProgram(program)
        gl.useProgram(program)

        val positionVelocitiesBlockIndex = IntPtr.allocate(arena)
        gl.genBuffers(1, positionVelocitiesBlockIndex)

        val _ssbo = IntPtr.allocate(arena)
        gl.createBuffers(1, _ssbo)
        val ssbo =_ssbo.read()
        val floatBuffer = arena.allocate(Float.SIZE_BYTES * 2600000L)
        gl.namedBufferStorage(ssbo, floatBuffer.byteSize(), floatBuffer, GL.DYNAMIC_STORAGE_BIT)

        glfw.swapInterval(0) // 0 disable vsync, 1 enable vsync

        gl.viewport(0, 0, width, height)
        while (!destroyed) {
            logMs("-- FRAME") {

                logMs("glClear") {
                    gl.clear(GL.COLOR_BUFFER_BIT)
                }

                val thisTime = java.lang.System.nanoTime()
                val deltaMs = (thisTime - lastTime) / 1E6f
//            val deltaSeconds = deltaNs / 1E9f
//            glfwSetWindowTitle(window, deltaSeconds.toString())
                lastTime = thisTime

                val frame = logMs("receive frame") { world.frameChannel.receive() }

//            val extract = frame.extracts.entries.first { it.key::class.isSubclassOf(PositionVelocity::class) }
//            val extractPositionBuffer = extract.value.asByteBuffer().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                val extract = logMs("select extract") {
                    frame.extracts.entries.first {
                        it.key::class.isSubclassOf(PositionVelocity::class)
                    }
                }
                when (dataStrategy) {
                    DataStrategy.UBO -> {
                        val extractPositionBuffer = extract.value
                        gl.bindBuffer(GL.UNIFORM_BUFFER, positionVelocitiesBlockIndex.read())
                        gl.bufferData(GL.UNIFORM_BUFFER, extractPositionBuffer.byteSize(), extractPositionBuffer, GL.DYNAMIC_DRAW)
                        gl.bindBufferBase(GL.UNIFORM_BUFFER, 1, positionVelocitiesBlockIndex.read())
                    }

                    DataStrategy.SSBO -> logMs("buffer subdata") {
                        val extractPositionBuffer = extract.value
                        gl.bindBuffer(GL.SHADER_STORAGE_BUFFER, ssbo)
                        gl.bufferSubData(GL.SHADER_STORAGE_BUFFER, 0, extractPositionBuffer.byteSize(), extractPositionBuffer)
                        gl.bindBufferBase(GL.SHADER_STORAGE_BUFFER, 2, ssbo)
                    }

                    DataStrategy.Uniform -> {
                        TODO("Implement me")
//                    val extractPositionBuffer = extract.value.asFloatBuffer()
//                    gl.uniform1fv(0, extractPositionBuffer)
                    }
                }
                logMs("glDrawArraysInstanced") {
                    gl.drawArraysInstanced(GL.TRIANGLES, 0, 3, extract.value.byteSize().toInt() / 4 / 4)
                }

                logMs("glfwSwapBuffers") {
                    synchronized(lock) {
                        if (!destroyed) {
                            glfw.swapBuffers(window)
                        }
                    }
                }
                logger.info("Frame took {} ms \n", deltaMs)
                logMs("frame set rendered") {
                    frame.rendered.compareAndSet(expectedValue = false, newValue = true)
                }
            }
        }
    }

    fun winProcLoop() {
        /*
         * Start new thread to have the OpenGL context current in and which does
         * the rendering.
         */
        Thread { renderLoop() }.start()

        while (glfw.windowShouldClose(window) != GLFW.TRUE) {
            glfw.waitEvents()
        }
    }
}

private inline fun <T> logMs(label: String, block: () -> T): T {
    var result: T? = null
    val timeNs = measureNanoTime {
        result = block()
    }
    val timeMs = TimeUnit.NANOSECONDS.toMillis(timeNs)
    logger.info("$label {} ms \n", timeMs)
    return result!!
}