package com.regalo.hellokitty3d

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

class KittyRenderer3D : GLSurfaceView.Renderer {

    enum class Room(val displayName: String) {
        LIVING_ROOM("Sala Pastel"),
        GARDEN("Jardín Soleado"),
        POOL_TERRACE("Terraza Piscina")
    }

    enum class Outfit(val displayName: String) {
        BURGER("Hamburguesa"),
        DRESS("Vestido"),
        SWIMSUIT("Traje de Baño")
    }

    var currentRoom: Room = Room.LIVING_ROOM
        private set

    var currentOutfit: Outfit = Outfit.DRESS
        private set

    var yawAngle: Float = 25f
    var pitchAngle: Float = 15f
    var zoomDistance: Float = 6.5f
    var foamIntensity: Float = 0.0f

    private var surfaceWidth: Int = 1
    private var surfaceHeight: Int = 1

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var programId: Int = 0
    private var aPositionLoc: Int = 0
    private var aNormalLoc: Int = 0
    private var aTexCoordLoc: Int = 0
    private var uMvpMatrixLoc: Int = 0
    private var uModelMatrixLoc: Int = 0
    private var uColorTintLoc: Int = 0
    private var uLightPosLoc: Int = 0
    private var uViewPosLoc: Int = 0
    private var uTextureLoc: Int = 0

    private var roomTextureId: Int = 0
    private var outfitTextureId: Int = 0
    private var foamTextureId: Int = 0

    private lateinit var cubeVertexBuffer: FloatBuffer
    private lateinit var cubeNormalBuffer: FloatBuffer
    private lateinit var cubeTexCoordBuffer: FloatBuffer
    private var cubeVertexCount: Int = 0

    private lateinit var sphereVertexBuffer: FloatBuffer
    private lateinit var sphereNormalBuffer: FloatBuffer
    private lateinit var sphereTexCoordBuffer: FloatBuffer
    private var sphereVertexCount: Int = 0

    private val vertexShaderCode = """
        #version 300 es
        layout(location = 0) in vec3 aPosition;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec2 aTexCoord;

        uniform mat4 uMvpMatrix;
        uniform mat4 uModelMatrix;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec2 vTexCoord;

        void main() {
            vec4 worldPos = uModelMatrix * vec4(aPosition, 1.0);
            vWorldPos = worldPos.xyz;
            vNormal = mat3(uModelMatrix) * aNormal;
            vTexCoord = aTexCoord;
            gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        #version 300 es
        precision mediump float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec2 vTexCoord;

        uniform sampler2D uTexture;
        uniform vec4 uColorTint;
        uniform vec3 uLightPos;
        uniform vec3 uViewPos;

        out vec4 fragColor;

        void main() {
            vec3 norm = normalize(vNormal);
            vec3 lightDir = normalize(uLightPos - vWorldPos);
            vec3 viewDir = normalize(uViewPos - vWorldPos);
            vec3 halfDir = normalize(lightDir + viewDir);

            float ambientStrength = 0.36;
            vec3 ambient = ambientStrength * vec3(1.0, 0.96, 0.98);

            float diff = max(dot(norm, lightDir), 0.0);
            vec3 diffuse = diff * vec3(1.0, 0.97, 0.95);

            float specStrength = 0.35;
            float spec = pow(max(dot(norm, halfDir), 0.0), 32.0);
            vec3 specular = specStrength * spec * vec3(1.0, 1.0, 1.0);

            vec4 texColor = texture(uTexture, vTexCoord) * uColorTint;
            vec3 litColor = texColor.rgb * (ambient + diffuse) + specular;
            fragColor = vec4(litColor, texColor.a);
        }
    """.trimIndent()

    fun cycleRoom(): Room {
        val rooms = Room.entries
        currentRoom = rooms[(currentRoom.ordinal + 1) % rooms.size]
        rebuildRoomTexture()
        return currentRoom
    }

    fun cycleOutfit(): Outfit {
        val outfits = Outfit.entries
        currentOutfit = outfits[(currentOutfit.ordinal + 1) % outfits.size]
        if (currentOutfit == Outfit.SWIMSUIT) {
            foamIntensity = 1.0f
        } else {
            foamIntensity = 0.0f
        }
        rebuildOutfitTexture()
        return currentOutfit
    }

    fun triggerFoamBurst() {
        foamIntensity = (foamIntensity + 0.45f).coerceAtMost(1.5f)
        rebuildFoamTexture()
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.98f, 0.86f, 0.92f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        programId = createProgram(vertexShaderCode, fragmentShaderCode)
        aPositionLoc = GLES30.glGetAttribLocation(programId, "aPosition")
        aNormalLoc = GLES30.glGetAttribLocation(programId, "aNormal")
        aTexCoordLoc = GLES30.glGetAttribLocation(programId, "aTexCoord")

        uMvpMatrixLoc = GLES30.glGetUniformLocation(programId, "uMvpMatrix")
        uModelMatrixLoc = GLES30.glGetUniformLocation(programId, "uModelMatrix")
        uColorTintLoc = GLES30.glGetUniformLocation(programId, "uColorTint")
        uLightPosLoc = GLES30.glGetUniformLocation(programId, "uLightPos")
        uViewPosLoc = GLES30.glGetUniformLocation(programId, "uViewPos")
        uTextureLoc = GLES30.glGetUniformLocation(programId, "uTexture")

        buildCubeGeometry()
        buildSphereGeometry(28, 28)

        roomTextureId = generateTextureId()
        outfitTextureId = generateTextureId()
        foamTextureId = generateTextureId()

        rebuildRoomTexture()
        rebuildOutfitTexture()
        rebuildFoamTexture()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)

        val ratio = surfaceWidth.toFloat() / surfaceHeight.toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 45f, ratio, 0.1f, 50f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val bgColor = when (currentRoom) {
            Room.LIVING_ROOM -> floatArrayOf(0.98f, 0.87f, 0.93f, 1.0f)
            Room.GARDEN -> floatArrayOf(0.80f, 0.94f, 0.85f, 1.0f)
            Room.POOL_TERRACE -> floatArrayOf(0.76f, 0.91f, 0.99f, 1.0f)
        }
        GLES30.glClearColor(bgColor[0], bgColor[1], bgColor[2], bgColor[3])
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        GLES30.glUseProgram(programId)

        val radYaw = Math.toRadians(yawAngle.toDouble())
        val radPitch = Math.toRadians(pitchAngle.toDouble())

        val camX = (zoomDistance * cos(radPitch) * sin(radYaw)).toFloat()
        val camY = (zoomDistance * sin(radPitch)).toFloat().coerceIn(-1.5f, 5.5f)
        val camZ = (zoomDistance * cos(radPitch) * cos(radYaw)).toFloat()

        Matrix.setLookAtM(
            viewMatrix, 0,
            camX, camY + 0.9f, camZ,
            0f, 0.4f, 0f,
            0f, 1f, 0f
        )

        GLES30.glUniform3f(uLightPosLoc, 3.5f, 5.5f, 4.0f)
        GLES30.glUniform3f(uViewPosLoc, camX, camY + 0.9f, camZ)

        // Piso de la habitación actual
        drawCube(
            x = 0f, y = -1.1f, z = 0f,
            sx = 6.5f, sy = 0.25f, sz = 6.5f,
            rx = 0f, ry = 0f, rz = 0f,
            textureId = roomTextureId,
            tint = floatArrayOf(1f, 1f, 1f, 1f)
        )

        // Pared trasera decorativa
        drawCube(
            x = 0f, y = 0.6f, z = -3.1f,
            sx = 6.5f, sy = 3.2f, sz = 0.2f,
            rx = 0f, ry = 0f, rz = 0f,
            textureId = roomTextureId,
            tint = floatArrayOf(0.95f, 0.95f, 0.98f, 1f)
        )

        // Cabeza de Hello Kitty
        drawSphere(
            x = 0f, y = 0.75f, z = 0f,
            rx = 1.05f, ry = 0.85f, rz = 0.88f,
            textureId = outfitTextureId,
            tint = floatArrayOf(1f, 1f, 1f, 1f)
        )

        // Orejas izquierda y derecha
        drawSphere(
            x = -0.68f, y = 1.45f, z = -0.05f,
            rx = 0.34f, ry = 0.44f, rz = 0.28f,
            textureId = outfitTextureId,
            tint = floatArrayOf(1f, 1f, 1f, 1f)
        )
        drawSphere(
            x = 0.68f, y = 1.45f, z = -0.05f,
            rx = 0.34f, ry = 0.44f, rz = 0.28f,
            textureId = outfitTextureId,
            tint = floatArrayOf(1f, 1f, 1f, 1f)
        )

        // Moño característico
        val bowColor = when (currentOutfit) {
            Outfit.BURGER -> floatArrayOf(0.98f, 0.72f, 0.22f, 1f)
            Outfit.DRESS -> floatArrayOf(0.96f, 0.24f, 0.48f, 1f)
            Outfit.SWIMSUIT -> floatArrayOf(0.18f, 0.76f, 0.92f, 1f)
        }
        drawSphere(
            x = 0.56f, y = 1.38f, z = 0.48f,
            rx = 0.26f, ry = 0.20f, rz = 0.18f,
            textureId = outfitTextureId,
            tint = bowColor
        )
        drawSphere(
            x = 0.92f, y = 1.32f, z = 0.48f,
            rx = 0.26f, ry = 0.20f, rz = 0.18f,
            textureId = outfitTextureId,
            tint = bowColor
        )
        drawSphere(
            x = 0.74f, y = 1.35f, z = 0.55f,
            rx = 0.14f, ry = 0.14f, rz = 0.14f,
            textureId = outfitTextureId,
            tint = floatArrayOf(1f, 0.92f, 0.35f, 1f)
        )

        // Ojos y nariz amarilla
        drawSphere(
            x = -0.34f, y = 0.68f, z = 0.80f,
            rx = 0.08f, ry = 0.12f, rz = 0.07f,
            textureId = outfitTextureId,
            tint = floatArrayOf(0.12f, 0.12f, 0.14f, 1f)
        )
        drawSphere(
            x = 0.34f, y = 0.68f, z = 0.80f,
            rx = 0.08f, ry = 0.12f, rz = 0.07f,
            textureId = outfitTextureId,
            tint = floatArrayOf(0.12f, 0.12f, 0.14f, 1f)
        )
        drawSphere(
            x = 0f, y = 0.55f, z = 0.84f,
            rx = 0.11f, ry = 0.07f, rz = 0.07f,
            textureId = outfitTextureId,
            tint = floatArrayOf(0.99f, 0.82f, 0.15f, 1f)
        )

        // Cuerpo / Traje actual
        val bodyScale = when (currentOutfit) {
            Outfit.BURGER -> floatArrayOf(0.95f, 0.65f, 0.85f)
            Outfit.DRESS -> floatArrayOf(0.75f, 0.72f, 0.68f)
            Outfit.SWIMSUIT -> floatArrayOf(0.68f, 0.65f, 0.62f)
        }
        drawSphere(
            x = 0f, y = -0.35f, z = 0f,
            rx = bodyScale[0], ry = bodyScale[1], rz = bodyScale[2],
            textureId = outfitTextureId,
            tint = floatArrayOf(1f, 1f, 1f, 1f)
        )

        // Espuma interactiva si está activa (especialmente en traje de baño)
        if (foamIntensity > 0.05f) {
            val alpha = (foamIntensity * 0.75f).coerceIn(0.15f, 0.9f)
            drawSphere(
                x = -0.55f, y = -0.78f, z = 0.55f,
                rx = 0.32f * foamIntensity, ry = 0.18f * foamIntensity, rz = 0.30f * foamIntensity,
                textureId = foamTextureId,
                tint = floatArrayOf(1f, 1f, 1f, alpha)
            )
            drawSphere(
                x = 0.50f, y = -0.82f, z = 0.45f,
                rx = 0.28f * foamIntensity, ry = 0.16f * foamIntensity, rz = 0.26f * foamIntensity,
                textureId = foamTextureId,
                tint = floatArrayOf(1f, 1f, 1f, alpha)
            )
            drawSphere(
                x = 0.05f, y = -0.85f, z = 0.75f,
                rx = 0.35f * foamIntensity, ry = 0.15f * foamIntensity, rz = 0.28f * foamIntensity,
                textureId = foamTextureId,
                tint = floatArrayOf(1f, 1f, 1f, alpha)
            )
        }
    }

    private fun drawCube(
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        rx: Float, ry: Float, rz: Float,
        textureId: Int,
        tint: FloatArray
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.rotateM(modelMatrix, 0, rx, 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, ry, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, rz, 0f, 0f, 1f)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)

        uploadTransformAndTexture(textureId, tint)

        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glVertexAttribPointer(aPositionLoc, 3, GLES30.GL_FLOAT, false, 0, cubeVertexBuffer)

        GLES30.glEnableVertexAttribArray(aNormalLoc)
        GLES30.glVertexAttribPointer(aNormalLoc, 3, GLES30.GL_FLOAT, false, 0, cubeNormalBuffer)

        GLES30.glEnableVertexAttribArray(aTexCoordLoc)
        GLES30.glVertexAttribPointer(aTexCoordLoc, 2, GLES30.GL_FLOAT, false, 0, cubeTexCoordBuffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, cubeVertexCount)
        disableAttributes()
    }

    private fun drawSphere(
        x: Float, y: Float, z: Float,
        rx: Float, ry: Float, rz: Float,
        textureId: Int,
        tint: FloatArray
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, rx, ry, rz)

        uploadTransformAndTexture(textureId, tint)

        GLES30.glEnableVertexAttribArray(aPositionLoc)
        GLES30.glVertexAttribPointer(aPositionLoc, 3, GLES30.GL_FLOAT, false, 0, sphereVertexBuffer)

        GLES30.glEnableVertexAttribArray(aNormalLoc)
        GLES30.glVertexAttribPointer(aNormalLoc, 3, GLES30.GL_FLOAT, false, 0, sphereNormalBuffer)

        GLES30.glEnableVertexAttribArray(aTexCoordLoc)
        GLES30.glVertexAttribPointer(aTexCoordLoc, 2, GLES30.GL_FLOAT, false, 0, sphereTexCoordBuffer)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, sphereVertexCount)
        disableAttributes()
    }

    private fun uploadTransformAndTexture(textureId: Int, tint: FloatArray) {
        val vpMatrix = FloatArray(16)
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uMvpMatrixLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(uModelMatrixLoc, 1, false, modelMatrix, 0)
        GLES30.glUniform4fv(uColorTintLoc, 1, tint, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(uTextureLoc, 0)
    }

    private fun disableAttributes() {
        GLES30.glDisableVertexAttribArray(aPositionLoc)
        GLES30.glDisableVertexAttribArray(aNormalLoc)
        GLES30.glDisableVertexAttribArray(aTexCoordLoc)
    }

    private fun rebuildRoomTexture() {
        val bitmap = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (currentRoom) {
            Room.LIVING_ROOM -> {
                canvas.drawColor(Color.rgb(255, 232, 242))
                paint.color = Color.rgb(255, 195, 220)
                val step = 128f
                var y = 0f
                while (y < 1024f) {
                    var x = 0f
                    while (x < 1024f) {
                        if (((x / step).toInt() + (y / step).toInt()) % 2 == 0) {
                            canvas.drawRect(x, y, x + step, y + step, paint)
                        }
                        x += step
                    }
                    y += step
                }
            }

            Room.GARDEN -> {
                canvas.drawColor(Color.rgb(176, 232, 168))
                paint.color = Color.rgb(126, 204, 122)
                for (i in 0..40) {
                    val cx = ((i * 197) % 980) + 20f
                    val cy = ((i * 313) % 980) + 20f
                    canvas.drawCircle(cx, cy, 38f, paint)
                }
            }

            Room.POOL_TERRACE -> {
                val grad = LinearGradient(
                    0f, 0f, 1024f, 1024f,
                    Color.rgb(135, 220, 250),
                    Color.rgb(72, 175, 235),
                    Shader.TileMode.CLAMP
                )
                paint.shader = grad
                canvas.drawRect(0f, 0f, 1024f, 1024f, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 6f
                paint.color = Color.argb(120, 255, 255, 255)
                for (r in 1..6) {
                    canvas.drawCircle(512f, 512f, r * 110f, paint)
                }
            }
        }

        uploadBitmapToTexture(roomTextureId, bitmap)
        bitmap.recycle()
    }

    private fun rebuildOutfitTexture() {
        val bitmap = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (currentOutfit) {
            Outfit.BURGER -> {
                canvas.drawColor(Color.rgb(248, 198, 104))
                paint.color = Color.rgb(110, 58, 32)
                canvas.drawRect(0f, 360f, 1024f, 640f, paint)
                paint.color = Color.rgb(255, 212, 64)
                val cheese = Path().apply {
                    moveTo(0f, 640f)
                    lineTo(1024f, 640f)
                    lineTo(1024f, 740f)
                    lineTo(768f, 680f)
                    lineTo(512f, 760f)
                    lineTo(256f, 680f)
                    lineTo(0f, 740f)
                    close()
                }
                canvas.drawPath(cheese, paint)
            }

            Outfit.DRESS -> {
                canvas.drawColor(Color.rgb(255, 248, 251))
                paint.color = Color.rgb(255, 128, 175)
                val stripeWidth = 128f
                var x = 0f
                while (x < 1024f) {
                    canvas.drawRect(x, 0f, x + 42f, 1024f, paint)
                    x += stripeWidth
                }
            }

            Outfit.SWIMSUIT -> {
                canvas.drawColor(Color.rgb(120, 224, 245))
                paint.color = Color.rgb(255, 255, 255)
                var y = 80f
                while (y < 1024f) {
                    var x = 80f
                    while (x < 1024f) {
                        canvas.drawCircle(x, y, 22f, paint)
                        x += 160f
                    }
                    y += 160f
                }
            }
        }

        uploadBitmapToTexture(outfitTextureId, bitmap)
        bitmap.recycle()
    }

    private fun rebuildFoamTexture() {
        val bitmap = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0..55) {
            val cx = ((i * 251 + 90) % 920) + 52f
            val cy = ((i * 173 + 70) % 920) + 52f
            val radius = 35f + ((i * 29) % 55)
            paint.shader = RadialGradient(
                cx, cy, radius,
                Color.argb(235, 255, 255, 255),
                Color.argb(40, 220, 248, 255),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(cx, cy, radius, paint)
        }
        paint.shader = null

        uploadBitmapToTexture(foamTextureId, bitmap)
        bitmap.recycle()
    }

    private fun generateTextureId(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        return ids[0]
    }

    priv
