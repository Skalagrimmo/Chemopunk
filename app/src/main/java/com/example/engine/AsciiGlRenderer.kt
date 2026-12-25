package com.example.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.util.Log
import com.example.data.Enemy
import com.example.data.FloatingText
import com.example.data.Player
import com.example.data.TileType
import com.example.data.InteractiveObjectType
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

/**
 * OpenGL ES 2.0 Renderer for the 2.5D Isometric ASCII Wasteland Viewport.
 *
 * Implements GPU-accelerated:
 * - Dynamic vertex transformation with 2.5D isometric elevation projection
 * - Font Atlas glyph alpha compositing
 * - Real-time multi-source dynamic photon lighting
 * - Hardware spatial Bayer dither & CRT scanline shader passes
 */
class AsciiGlRenderer : GLSurfaceView.Renderer {

    companion object {
        private const val TAG = "AsciiGlRenderer"
    }

    // Thread-safe game state snapshot
    data class RenderSnapshot(
        val mapGrid: List<List<TileType>> = emptyList(),
        val player: Player = Player(),
        val enemies: List<Enemy> = emptyList(),
        val lightSources: List<LightSource> = emptyList(),
        val interactiveObjects: Map<Pair<Int, Int>, com.example.data.InteractiveObject> = emptyMap(),
        val selectedTile: Pair<Int, Int>? = null,
        val discoveredTiles: Set<Pair<Int, Int>> = emptySet(),
        val floatingTexts: List<FloatingText> = emptyList(),
        val paletteIndex: Int = 0,
        val panOffsetX: Float = 0f,
        val panOffsetY: Float = 0f,
        val shakeIntensity: Float = 0f,
        val shakeStartTime: Long = 0L,
        val zoomLevel: Float = 1.05f,
        val scanlineIntensity: Float = 0.55f,
        val ditherStrength: Float = 1.0f,
        val enableSubPixel: Boolean = false,
        val zoneId: String = "sector7"
    )

    private val stateLock = Any()
    private var pendingSnapshot = RenderSnapshot()
    private var currentSnapshot = RenderSnapshot()

    // OpenGL Matrices & Shader Handles
    private var programId = 0
    private var fontAtlasTextureId = 0
    private var subPixelAtlasTextureId = 0

    private val mvpMatrix = FloatArray(16)
    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)

    private var uMVPMatrixLoc = -1
    private var uTimeLoc = -1
    private var uViewportSizeLoc = -1
    private var uFontAtlasLoc = -1
    private var uSubPixelAtlasLoc = -1
    private var uRenderModeLoc = -1
    private var uLightMapLoc = -1
    private var uUseLightMapLoc = -1
    private var uScanlineIntensityLoc = -1
    private var uDitherStrengthLoc = -1
    private var uResolutionLoc = -1

    // Custom Ramp & Edge Isolation Uniform Locations
    private var uEdgeIsolationStrengthLoc = -1
    private var uRampQuantizationLoc = -1
    private var uRampHighlightTintLoc = -1
    private var uRampShadowTintLoc = -1
    private var uEdgeTintLoc = -1

    // Sharpness and Ambient Darkness Uniform Locations
    private var uSharpnessLoc = -1
    private var uAmbientDarknessLoc = -1

    // Shader-Based Light Map & Distance Lighting Uniform Locations
    private var uMapDimensionsLoc = -1
    private var uFlashlightEnabledLoc = -1
    private var uFlashlightPosLoc = -1
    private var uFlashlightParamsLoc = -1
    private var uFlashlightColorLoc = -1
    private var uEnvLightCountLoc = -1
    private var uEnvLightPosLoc = -1
    private var uEnvLightColorLoc = -1

    private var aPositionLoc = -1
    private var aTexCoordLoc = -1
    private var aFgColorLoc = -1
    private var aBgColorLoc = -1
    private var aLightParamsLoc = -1
    private var aLightColorLoc = -1
    private var aEdgeParamsLoc = -1

    private var surfaceWidth = 1080
    private var surfaceHeight = 1920
    private val startTimeMs = System.currentTimeMillis()

    // Lighting Engine and Buffers
    private val lightingEngine = DynamicLightingEngine()
    private val lightMapBuffer = LightMapBuffer(width = 32, height = 32, lightingEngine = lightingEngine)
    val dynamicLightMapSystem = GlDynamicLightMapSystem(mapWidth = 32, mapHeight = 32)
    private val characterBuffer = AsciiCharacterBuffer(maxQuads = 12288)
    private val subPixelBuffer by lazy(LazyThreadSafetyMode.NONE) { AsciiCharacterBuffer(maxQuads = 8192) }
    private val activeLightsBuffer = mutableListOf<LightSource>()
    val mesh3dRenderer = Ascii3dMeshRenderer()

    fun updateState(snapshot: RenderSnapshot) {
        synchronized(stateLock) {
            pendingSnapshot = snapshot
        }
    }

    fun updateCamera(panX: Float, panY: Float, zoom: Float) {
        synchronized(stateLock) {
            pendingSnapshot = pendingSnapshot.copy(panOffsetX = panX, panOffsetY = panY, zoomLevel = zoom)
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)

        // Compile and link custom OpenGL ES 2.0 Shaders
        programId = AsciiShaders.createProgram()
        if (programId == 0) {
            Log.e(TAG, "Failed to create OpenGL ES 2.0 Shader Program")
            return
        }

        // Cache uniform and attribute locations
        uMVPMatrixLoc = GLES20.glGetUniformLocation(programId, "u_MVPMatrix")
        uTimeLoc = GLES20.glGetUniformLocation(programId, "u_Time")
        uViewportSizeLoc = GLES20.glGetUniformLocation(programId, "u_ViewportSize")
        uFontAtlasLoc = GLES20.glGetUniformLocation(programId, "u_FontAtlas")
        uSubPixelAtlasLoc = GLES20.glGetUniformLocation(programId, "u_SubPixelAtlas")
        uRenderModeLoc = GLES20.glGetUniformLocation(programId, "u_RenderMode")
        uLightMapLoc = GLES20.glGetUniformLocation(programId, "u_LightMap")
        uUseLightMapLoc = GLES20.glGetUniformLocation(programId, "u_UseLightMap")
        uScanlineIntensityLoc = GLES20.glGetUniformLocation(programId, "u_ScanlineIntensity")
        uDitherStrengthLoc = GLES20.glGetUniformLocation(programId, "u_DitherStrength")
        uResolutionLoc = GLES20.glGetUniformLocation(programId, "u_Resolution")
        uMapDimensionsLoc = GLES20.glGetUniformLocation(programId, "u_MapDimensions")

        uSharpnessLoc = GLES20.glGetUniformLocation(programId, "u_Sharpness")
        uAmbientDarknessLoc = GLES20.glGetUniformLocation(programId, "u_AmbientDarkness")

        uEdgeIsolationStrengthLoc = GLES20.glGetUniformLocation(programId, "u_EdgeIsolationStrength")
        uRampQuantizationLoc = GLES20.glGetUniformLocation(programId, "u_RampQuantization")
        uRampHighlightTintLoc = GLES20.glGetUniformLocation(programId, "u_RampHighlightTint")
        uRampShadowTintLoc = GLES20.glGetUniformLocation(programId, "u_RampShadowTint")
        uEdgeTintLoc = GLES20.glGetUniformLocation(programId, "u_EdgeTint")

        uFlashlightEnabledLoc = GLES20.glGetUniformLocation(programId, "u_FlashlightEnabled")
        uFlashlightPosLoc = GLES20.glGetUniformLocation(programId, "u_FlashlightPos")
        uFlashlightParamsLoc = GLES20.glGetUniformLocation(programId, "u_FlashlightParams")
        uFlashlightColorLoc = GLES20.glGetUniformLocation(programId, "u_FlashlightColor")
        uEnvLightCountLoc = GLES20.glGetUniformLocation(programId, "u_EnvLightCount")
        uEnvLightPosLoc = GLES20.glGetUniformLocation(programId, "u_EnvLightPos")
        uEnvLightColorLoc = GLES20.glGetUniformLocation(programId, "u_EnvLightColor")

        aPositionLoc = GLES20.glGetAttribLocation(programId, "a_Position")
        aTexCoordLoc = GLES20.glGetAttribLocation(programId, "a_TexCoord")
        aFgColorLoc = GLES20.glGetAttribLocation(programId, "a_FgColor")
        aBgColorLoc = GLES20.glGetAttribLocation(programId, "a_BgColor")
        aLightParamsLoc = GLES20.glGetAttribLocation(programId, "a_LightParams")
        aLightColorLoc = GLES20.glGetAttribLocation(programId, "a_LightColor")
        aEdgeParamsLoc = GLES20.glGetAttribLocation(programId, "a_EdgeParams")

        // Generate 256x256 Font Atlas texture
        fontAtlasTextureId = FontAtlasGenerator.createFontAtlasTexture()

        // Generate sub-pixel glyph atlas texture (64 enhanced glyphs)
        subPixelAtlasTextureId = SubPixelGlyphAtlas.createSubPixelAtlasTexture()

        // Initialize GPU dynamic light map texture
        dynamicLightMapSystem.initGl()

        // Initialize 3D Mesh to 2D ASCII Luminance Shader Pipeline
        mesh3dRenderer.init()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        GLES20.glViewport(0, 0, width, height)

        // Setup 2D Screen Orthographic Projection Matrix: (0,0) top-left to (width, height) bottom-right
        Matrix.orthoM(projectionMatrix, 0, 0f, width.toFloat(), height.toFloat(), 0f, -100f, 100f)
        Matrix.setIdentityM(viewMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
    }

    override fun onDrawFrame(gl: GL10?) {
        synchronized(stateLock) {
            currentSnapshot = pendingSnapshot
        }

        val animTime = (System.currentTimeMillis() - startTimeMs) / 1000f

        // Clear Screen with Palette Background Color
        val (bgR, bgG, bgB) = getPaletteClearColor(currentSnapshot.paletteIndex)
        GLES20.glClearColor(bgR, bgG, bgB, 1.0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (programId == 0 || fontAtlasTextureId == 0) return

        GLES20.glUseProgram(programId)

        // Upload Standard Uniforms
        GLES20.glUniformMatrix4fv(uMVPMatrixLoc, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(uTimeLoc, animTime)
        GLES20.glUniform2f(uViewportSizeLoc, surfaceWidth.toFloat(), surfaceHeight.toFloat())
        GLES20.glUniform1f(uScanlineIntensityLoc, currentSnapshot.scanlineIntensity)
        GLES20.glUniform1f(uDitherStrengthLoc, currentSnapshot.ditherStrength)
        GLES20.glUniform2f(uResolutionLoc, surfaceWidth.toFloat(), surfaceHeight.toFloat())

        // Upload Custom Ramp & Edge Isolation Uniforms
        val rampType = CustomRampEngine.RampType.fromIndex(currentSnapshot.paletteIndex)
        val (hiR, hiG, hiB) = rampType.highlightTint
        val (shR, shG, shB) = rampType.shadowTint
        val (edR, edG, edB) = rampType.edgeTint

        if (uEdgeIsolationStrengthLoc != -1) {
            GLES20.glUniform1f(uEdgeIsolationStrengthLoc, 1.0f)
        }
        if (uRampQuantizationLoc != -1) {
            GLES20.glUniform1f(uRampQuantizationLoc, rampType.quantizationSteps)
        }
        if (uRampHighlightTintLoc != -1) {
            GLES20.glUniform3f(uRampHighlightTintLoc, hiR, hiG, hiB)
        }
        if (uRampShadowTintLoc != -1) {
            GLES20.glUniform3f(uRampShadowTintLoc, shR, shG, shB)
        }
        if (uEdgeTintLoc != -1) {
            GLES20.glUniform3f(uEdgeTintLoc, edR, edG, edB)
        }

        // Upload Sharpness & Adaptive Ambient Darkness Uniforms
        if (uSharpnessLoc != -1) {
            GLES20.glUniform1f(uSharpnessLoc, 1.85f)
        }
        if (uAmbientDarknessLoc != -1) {
            GLES20.glUniform1f(uAmbientDarknessLoc, 0.85f)
        }

        // Bind Font Atlas Texture to Texture Unit 0
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fontAtlasTextureId)
        GLES20.glUniform1i(uFontAtlasLoc, 0)

        // Bind Dynamic LightMap Texture to Texture Unit 1
        if (dynamicLightMapSystem.textureId != 0 && uLightMapLoc != -1) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, dynamicLightMapSystem.textureId)
            GLES20.glUniform1i(uLightMapLoc, 1)
            if (uUseLightMapLoc != -1) {
                GLES20.glUniform1i(uUseLightMapLoc, 1)
            }
        } else if (uUseLightMapLoc != -1) {
            GLES20.glUniform1i(uUseLightMapLoc, 0)
        }

        // Build 2.5D Isometric World Quads into Double-Buffered Vertex Stream
        buildWorldGeometry(animTime)

        // Upload LightMap & Distance Lighting Uniforms
        val mapGrid = currentSnapshot.mapGrid
        val mapRows = if (mapGrid.isNotEmpty()) mapGrid.size.toFloat() else 32.0f
        val mapCols = if (mapGrid.isNotEmpty() && mapGrid[0].isNotEmpty()) mapGrid[0].size.toFloat() else 32.0f

        if (uMapDimensionsLoc != -1) {
            GLES20.glUniform2f(uMapDimensionsLoc, mapCols, mapRows)
        }

        // Upload Flashlight Uniforms
        val player = currentSnapshot.player
        val facingRad = Math.toRadians(player.angleDegrees.toDouble()).toFloat()
        val innerConeCos = kotlin.math.cos(Math.toRadians(26.0)).toFloat()
        val outerConeCos = kotlin.math.cos(Math.toRadians(48.0)).toFloat()
        val flicker = (kotlin.math.sin(animTime * 14.5f) * 0.04f + kotlin.math.sin(animTime * 28.0f) * 0.02f)

        if (uFlashlightEnabledLoc != -1) {
            GLES20.glUniform1i(uFlashlightEnabledLoc, 1)
        }
        if (uFlashlightPosLoc != -1) {
            GLES20.glUniform3f(uFlashlightPosLoc, player.x, player.y, facingRad)
        }
        if (uFlashlightParamsLoc != -1) {
            GLES20.glUniform4f(uFlashlightParamsLoc, 9.0f, innerConeCos, outerConeCos, 1.45f)
        }
        if (uFlashlightColorLoc != -1) {
            GLES20.glUniform4f(uFlashlightColorLoc, 0.90f, 0.96f, 1.0f, flicker)
        }

        // Upload Environmental Lights Uniforms (up to 6 lights)
        val envPosArray = FloatArray(24)
        val envColorArray = FloatArray(24)
        var envLightCount = 0

        for (light in activeLightsBuffer) {
            if (light.type != LightType.PLAYER_FLASHLIGHT && envLightCount < 6) {
                val idx = envLightCount * 4
                envPosArray[idx] = light.gridX
                envPosArray[idx + 1] = light.gridY
                envPosArray[idx + 2] = light.radius
                envPosArray[idx + 3] = light.intensity

                envColorArray[idx] = light.colorR / 255f
                envColorArray[idx + 1] = light.colorG / 255f
                envColorArray[idx + 2] = light.colorB / 255f
                envColorArray[idx + 3] = light.pulseSpeed

                envLightCount++
            }
        }

        if (uEnvLightCountLoc != -1) {
            GLES20.glUniform1i(uEnvLightCountLoc, envLightCount)
        }
        if (uEnvLightPosLoc != -1 && envLightCount > 0) {
            GLES20.glUniform4fv(uEnvLightPosLoc, 6, envPosArray, 0)
        }
        if (uEnvLightColorLoc != -1 && envLightCount > 0) {
            GLES20.glUniform4fv(uEnvLightColorLoc, 6, envColorArray, 0)
        }

        val vertexCount = characterBuffer.vertexCount
        if (vertexCount == 0) return

        val floatBuffer = characterBuffer.floatBuffer

        // Bind Vertex Attributes
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        floatBuffer.position(AsciiCharacterBuffer.POS_OFFSET)
        GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        floatBuffer.position(AsciiCharacterBuffer.TEX_OFFSET)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        GLES20.glEnableVertexAttribArray(aFgColorLoc)
        floatBuffer.position(AsciiCharacterBuffer.FG_OFFSET)
        GLES20.glVertexAttribPointer(aFgColorLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        GLES20.glEnableVertexAttribArray(aBgColorLoc)
        floatBuffer.position(AsciiCharacterBuffer.BG_OFFSET)
        GLES20.glVertexAttribPointer(aBgColorLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        GLES20.glEnableVertexAttribArray(aLightParamsLoc)
        floatBuffer.position(AsciiCharacterBuffer.LIGHT_PARAMS_OFFSET)
        GLES20.glVertexAttribPointer(aLightParamsLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        GLES20.glEnableVertexAttribArray(aLightColorLoc)
        floatBuffer.position(AsciiCharacterBuffer.LIGHT_COLOR_OFFSET)
        GLES20.glVertexAttribPointer(aLightColorLoc, 3, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)

        if (aEdgeParamsLoc != -1) {
            GLES20.glEnableVertexAttribArray(aEdgeParamsLoc)
            floatBuffer.position(AsciiCharacterBuffer.EDGE_PARAMS_OFFSET)
            GLES20.glVertexAttribPointer(aEdgeParamsLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, floatBuffer)
        }

        // Execute GPU Draw Call (main geometry)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)

        // Cleanup Attribute Pointers (main geometry)
        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
        GLES20.glDisableVertexAttribArray(aFgColorLoc)
        GLES20.glDisableVertexAttribArray(aBgColorLoc)
        GLES20.glDisableVertexAttribArray(aLightParamsLoc)
        GLES20.glDisableVertexAttribArray(aLightColorLoc)
        if (aEdgeParamsLoc != -1) {
            GLES20.glDisableVertexAttribArray(aEdgeParamsLoc)
        }

        // ── Sub-Pixel Render Pass ──
        if (currentSnapshot.enableSubPixel && subPixelBuffer.vertexCount > 0) {
            val spVertexCount = subPixelBuffer.vertexCount
            val spFloatBuffer = subPixelBuffer.floatBuffer

            // Bind sub-pixel atlas to texture unit 0 and set render mode
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, subPixelAtlasTextureId)
            GLES20.glUniform1i(uFontAtlasLoc, 0)
            if (uRenderModeLoc != -1) {
                GLES20.glUniform1i(uRenderModeLoc, 1)
            }

            // Bind vertex attributes for sub-pixel buffer
            GLES20.glEnableVertexAttribArray(aPositionLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.POS_OFFSET)
            GLES20.glVertexAttribPointer(aPositionLoc, 3, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            GLES20.glEnableVertexAttribArray(aTexCoordLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.TEX_OFFSET)
            GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            GLES20.glEnableVertexAttribArray(aFgColorLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.FG_OFFSET)
            GLES20.glVertexAttribPointer(aFgColorLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            GLES20.glEnableVertexAttribArray(aBgColorLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.BG_OFFSET)
            GLES20.glVertexAttribPointer(aBgColorLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            GLES20.glEnableVertexAttribArray(aLightParamsLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.LIGHT_PARAMS_OFFSET)
            GLES20.glVertexAttribPointer(aLightParamsLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            GLES20.glEnableVertexAttribArray(aLightColorLoc)
            spFloatBuffer.position(AsciiCharacterBuffer.LIGHT_COLOR_OFFSET)
            GLES20.glVertexAttribPointer(aLightColorLoc, 3, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)

            if (aEdgeParamsLoc != -1) {
                GLES20.glEnableVertexAttribArray(aEdgeParamsLoc)
                spFloatBuffer.position(AsciiCharacterBuffer.EDGE_PARAMS_OFFSET)
                GLES20.glVertexAttribPointer(aEdgeParamsLoc, 4, GLES20.GL_FLOAT, false, AsciiCharacterBuffer.VERTEX_STRIDE, spFloatBuffer)
            }

            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, spVertexCount)

            GLES20.glDisableVertexAttribArray(aPositionLoc)
            GLES20.glDisableVertexAttribArray(aTexCoordLoc)
            GLES20.glDisableVertexAttribArray(aFgColorLoc)
            GLES20.glDisableVertexAttribArray(aBgColorLoc)
            GLES20.glDisableVertexAttribArray(aLightParamsLoc)
            GLES20.glDisableVertexAttribArray(aLightColorLoc)
            if (aEdgeParamsLoc != -1) {
                GLES20.glDisableVertexAttribArray(aEdgeParamsLoc)
            }

            // Restore render mode and font atlas
            if (uRenderModeLoc != -1) {
                GLES20.glUniform1i(uRenderModeLoc, 0)
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fontAtlasTextureId)
        }
    }

    private fun buildWorldGeometry(animTime: Float) {
        characterBuffer.beginWrite()
        val snap = currentSnapshot
        if (snap.enableSubPixel) subPixelBuffer.beginWrite()
        val mapGrid = snap.mapGrid
        if (mapGrid.isEmpty()) {
            characterBuffer.finishWrite()
            if (snap.enableSubPixel) subPixelBuffer.finishWrite()
            return
        }

        val rows = mapGrid.size
        val cols = mapGrid[0].size
        val player = snap.player
        val zoom = snap.zoomLevel

        // Screen-shake on heavy hits / damage (decays over 0.5s from trigger time)
        val shakeElapsed = (System.currentTimeMillis() - snap.shakeStartTime) / 1000f
        val shakeMag = if (snap.shakeStartTime > 0L && shakeElapsed in 0f..0.5f) {
            snap.shakeIntensity * (1f - shakeElapsed / 0.5f)
        } else 0f
        val shakeX = if (shakeMag > 0f) (Math.random().toFloat() - 0.5f) * 2f * shakeMag else 0f
        val shakeY = if (shakeMag > 0f) (Math.random().toFloat() - 0.5f) * 2f * shakeMag else 0f

        val centerX = surfaceWidth * 0.5f + snap.panOffsetX + shakeX
        val centerY = surfaceHeight * 0.44f + snap.panOffsetY + shakeY

        // Assemble active light sources
        activeLightsBuffer.clear()
        activeLightsBuffer.add(
            LightSource(
                id = "player_torch",
                gridX = player.x,
                gridY = player.y,
                elevation = 0.5f,
                colorR = 210,
                colorG = 240,
                colorB = 255,
                intensity = 1.35f,
                radius = 8.5f,
                type = LightType.PLAYER_FLASHLIGHT,
                isDirectional = true,
                directionAngleDeg = player.angleDegrees,
                coneAngleDeg = 75f,
                flickerFrequency = 7.0f,
                flickerIntensity = 0.06f
            )
        )
        activeLightsBuffer.addAll(snap.lightSources)

        // Environmental light sources
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                when (mapGrid[r][c]) {
                    TileType.TOXIC_POOL -> {
                        activeLightsBuffer.add(
                            LightSource(
                                id = "toxic_${c}_${r}",
                                gridX = c + 0.5f,
                                gridY = r + 0.5f,
                                colorR = 40,
                                colorG = 255,
                                colorB = 90,
                                intensity = 1.05f,
                                radius = 3.2f,
                                type = LightType.BIO_LUMINESCENT,
                                flickerFrequency = 5.0f,
                                flickerIntensity = 0.18f,
                                pulseSpeed = 4.5f
                            )
                        )
                    }
                    TileType.EXTRACTION_LIFT -> {
                        activeLightsBuffer.add(
                            LightSource(
                                id = "lift_${c}_${r}",
                                gridX = c + 0.5f,
                                gridY = r + 0.5f,
                                colorR = 255,
                                colorG = 220,
                                colorB = 60,
                                intensity = 1.4f,
                                radius = 4.8f,
                                type = LightType.EXTRACTION_BEACON,
                                pulseSpeed = 6.0f
                            )
                        )
                    }
                    else -> {}
                }
            }
        }

        // Recompute CPU-side per-tile lighting, shadows & fog-of-war state for the vertex pipeline.
        // Without this call the LightMapBuffer stays zero-initialized (isFOWHidden = true everywhere),
        // which renders the whole world as near-invisible fog-of-war dots.
        lightMapBuffer.computeLightMap(
            mapGrid = mapGrid,
            lightSources = activeLightsBuffer,
            discoveredTiles = snap.discoveredTiles,
            animTime = animTime
        )

        // Update GPU Dynamic Light-Map Subsystem
        dynamicLightMapSystem.updateAndUpload(
            mapGrid = mapGrid,
            player = player,
            enemies = snap.enemies,
            externalLights = activeLightsBuffer,
            discoveredTiles = snap.discoveredTiles,
            animTime = animTime
        )


        // Depth sorted 2.5D Isometric Rendering (r + c from back to front)
        val maxDepth = rows + cols
        for (depth in 0..maxDepth) {
            for (r in 0 until rows) {
                val c = depth - r
                if (c in 0 until cols) {
                    val tile = mapGrid[r][c]

                    val elevation = if (tile == TileType.WALL) 0.5f else 0f
                    val lighting = lightMapBuffer.getTileLighting(c, r, elevation)

                    if (lighting.isFOWHidden) {
                        val (isoX, isoY) = characterBuffer.gridToIso(c + 0.5f, r + 0.5f, 0f, centerX, centerY, player.x, player.y, zoom)
                        if (isoX in -40f..surfaceWidth + 40f && isoY in -40f..surfaceHeight + 40f) {
                            characterBuffer.pushCharCell(
                                cx = isoX, cy = isoY,
                                halfW = 4f * zoom, halfH = 4f * zoom, z = 0f,
                                char = '.',
                                fgR = 0.12f, fgG = 0.16f, fgB = 0.22f, fgA = 0.35f
                            )
                        }
                        continue
                    }

                    // Render 2.5D Isometric Tile
                    val isSelected = (snap.selectedTile?.first == c && snap.selectedTile?.second == r)
                    renderIsoTileGl(tile, c, r, centerX, centerY, player.x, player.y, zoom, lighting, isSelected, animTime, snap.paletteIndex)

                    // Render Enemies on this tile
                    for (enemy in snap.enemies) {
                        if (!enemy.isAlive || enemy.x.toInt() != c || enemy.y.toInt() != r) continue
                        val enemyLighting = lightMapBuffer.sampleInterpolatedLighting(
                            gridX = enemy.x,
                            gridY = enemy.y,
                            elevation = 0.42f
                        )
                        if (!enemyLighting.isFOWHidden) {
                            renderEnemyGl(enemy, centerX, centerY, player.x, player.y, zoom, enemyLighting, isSelected, animTime, snap.paletteIndex)
                        }
                    }

                    // Render Player Character
                    if (player.x.toInt() == c && player.y.toInt() == r) {
                        val playerLighting = lightMapBuffer.sampleInterpolatedLighting(
                            gridX = player.x,
                            gridY = player.y,
                            elevation = 0.42f
                        )
                        renderPlayerGl(player, centerX, centerY, zoom, playerLighting, animTime, snap.paletteIndex)
                    }
                }
            }
        }

        // ── Sub-Pixel Tile Generation Pass ──
        if (snap.enableSubPixel) {
            renderSubPixelTiles(mapGrid, player, snap.enemies, snap.interactiveObjects, snap.lightSources, centerX, centerY, zoom, animTime)
        }

        // Render Floating Damage/Telemetry Texts
        val curTime = System.currentTimeMillis()
        snap.floatingTexts.forEach { ft ->
            val age = curTime - ft.spawnTime
            if (age < ft.durationMs) {
                val progress = age.toFloat() / ft.durationMs.toFloat()
                val elevationOffset = progress * 1.8f
                val (ftX, ftY) = characterBuffer.gridToIso(ft.x, ft.y, elevationOffset, centerX, centerY, player.x, player.y, zoom)
                val alpha = (1.0f - progress).coerceIn(0f, 1f)

                val colInt = ft.colorHex.toInt()
                val rF = ((colInt shr 16) and 0xFF) / 255f
                val gF = ((colInt shr 8) and 0xFF) / 255f
                val bF = (colInt and 0xFF) / 255f

                characterBuffer.pushText(
                    startX = ftX - (ft.text.length * 5.5f * zoom),
                    startY = ftY - 30f * zoom,
                    text = ft.text,
                    charW = 11f * zoom,
                    charH = 15f * zoom,
                    z = 1.0f,
                    fgR = rF, fgG = gF, fgB = bF, fgA = alpha
                )
            }
        }

        // Finalize geometry back-buffer and atomic swap to front buffer
        characterBuffer.finishWrite()
        if (snap.enableSubPixel) subPixelBuffer.finishWrite()
    }

    /**
     * Renders tiles using the sub-pixel SDF pipeline into the sub-pixel buffer.
     * Each cell's primitives are evaluated at 6 sub-pixel sample points to produce
     * smooth intensity fields that map to the 64-glyph sub-pixel atlas.
     */
    private fun renderSubPixelTiles(
        mapGrid: List<List<TileType>>,
        player: Player,
        enemies: List<Enemy>,
        interactiveObjects: Map<Pair<Int, Int>, com.example.data.InteractiveObject>,
        lightSources: List<LightSource>,
        centerX: Float,
        centerY: Float,
        zoom: Float,
        animTime: Float
    ) {
        val rows = mapGrid.size
        if (rows == 0) return
        val cols = mapGrid[0].size
        val camX = player.x
        val camY = player.y

        // Generate render primitives for the visible region
        val primitives = PrimitiveGenerator.generatePrimitives(
            mapGrid = mapGrid,
            player = player,
            enemies = enemies,
            interactiveObjects = interactiveObjects,
            tileSize = 1f,
            viewMinX = 0,
            viewMinY = 0,
            viewMaxX = cols,
            viewMaxY = rows
        )

        // Depth-sorted rendering matching the main pass
        val maxDepth = rows + cols
        for (depth in 0..maxDepth) {
            for (r in 0 until rows) {
                val c = depth - r
                if (c !in 0 until cols) continue

                val cell = primitives.firstOrNull { it.gridX == c && it.gridY == r } ?: continue
                if (cell.primitives.isEmpty()) continue

                val tile = mapGrid[r][c]
                val elevation = if (tile == TileType.WALL) 0.5f else 0f

                val lighting = lightMapBuffer.getTileLighting(c, r, elevation)
                if (lighting.isFOWHidden) continue

                val (baseX, baseY) = characterBuffer.gridToIso(
                    c.toFloat(), r.toFloat(), elevation,
                    centerX, centerY, camX, camY, zoom
                )
                if (baseX < -60f || baseX > surfaceWidth + 60f || baseY < -60f || baseY > surfaceHeight + 60f) continue

                // Compute cell colors with lighting
                val worldX = c + 0.5f
                val worldY = r + 0.5f
                val baseColor = CellColorComputer.tileBaseColor(tile)
                val litColor = CellColorComputer.applyLighting(baseColor, worldX, worldY, lightSources)

                // Sample intensity field for all primitives in this cell
                val cellW = 1f
                val cellH = 1f

                // Accumulate SDF layers
                val sdfLayers = cell.primitives.map { prim ->
                    Triple(prim.sdf, prim.weight, prim.blendMode)
                }
                val intensityField = IntensityFieldGenerator.accumulateLayers(
                    cellMinX = 0f, cellMinY = 0f, cellW = cellW, cellH = cellH,
                    edgeSoftness = 0.02f, layers = sdfLayers
                )

                // Map to sub-pixel glyph pattern
                val patternIndex = intensityField.toPatternIndex()

                // Skip empty cells (all zeros)
                if (patternIndex == 0) continue

                // Look up UV coordinates in the sub-pixel atlas
                val uv = SubPixelGlyphAtlas.glyphUvs[patternIndex]

                // Use the dominant primitive's color for the cell
                val dominantPrim = cell.primitives.maxByOrNull { it.priority * it.weight }!!
                val blendedColor = CellColorComputer.blendPrimitiveColor(
                    litColor, dominantPrim.colorR, dominantPrim.colorG, dominantPrim.colorB,
                    dominantPrim.weight, dominantPrim.glow
                )

                val halfW = 20f * zoom
                val halfH = 14f * zoom

                // Push sub-pixel quad to the sub-pixel buffer
                subPixelBuffer.pushQuad(
                    x0 = baseX - halfW, y0 = baseY - halfH,
                    x1 = baseX + halfW, y1 = baseY - halfH,
                    x2 = baseX + halfW, y2 = baseY + halfH,
                    x3 = baseX - halfW, y3 = baseY + halfH,
                    z = elevation + 0.01f,
                    char = ' ',  // ignored; UVs are overridden below
                    fgR = blendedColor.fgR, fgG = blendedColor.fgG, fgB = blendedColor.fgB, fgA = blendedColor.fgA,
                    bgR = blendedColor.bgR, bgG = blendedColor.bgG, bgB = blendedColor.bgB, bgA = blendedColor.bgA,
                    lightIntensity = blendedColor.lightIntensity,
                    dither = 1.0f,
                    glow = if (blendedColor.glow > 0.3f) 1.0f else 0.0f,
                    wave = if (tile == TileType.TOXIC_POOL) 1.0f else 0.0f,
                    tintR = lighting.colorR / 255f, tintG = lighting.colorG / 255f, tintB = lighting.colorB / 255f,
                    gridX = c.toFloat(), gridY = r.toFloat()
                )

                // Override the last 6 vertices' UVs with sub-pixel atlas coordinates
                // The pushQuad method sets UVs via FontAtlasGenerator; we need to patch them
                patchLastQuadUvs(uv)
            }
        }
    }

    /**
     * Patches the UV coordinates of the last pushed quad in the sub-pixel buffer
     * to point to the sub-pixel atlas instead of the default font atlas.
     */
    private fun patchLastQuadUvs(uv: FloatArray) {
        val arr = subPixelBuffer.rawArray
        val baseIdx = subPixelBuffer.currentFloatIdx - AsciiCharacterBuffer.FLOATS_PER_QUAD
        for (v in 0 until AsciiCharacterBuffer.VERTICES_PER_QUAD) {
            val vIdx = baseIdx + v * AsciiCharacterBuffer.FLOATS_PER_VERTEX + AsciiCharacterBuffer.TEX_OFFSET
            when (v) {
                0 -> { arr[vIdx] = uv[0]; arr[vIdx + 1] = uv[1] }
                1 -> { arr[vIdx] = uv[2]; arr[vIdx + 1] = uv[1] }
                2 -> { arr[vIdx] = uv[2]; arr[vIdx + 1] = uv[3] }
                3 -> { arr[vIdx] = uv[0]; arr[vIdx + 1] = uv[1] }
                4 -> { arr[vIdx] = uv[2]; arr[vIdx + 1] = uv[3] }
                5 -> { arr[vIdx] = uv[0]; arr[vIdx + 1] = uv[3] }
            }
        }
    }

    // The art pass shares a single atlas and one batched vertex stream.
    private fun worldArt(gx: Float, gy: Float, lighting: TileLighting, minLight: Float = 0.58f) =
        IndustrialWorldArt(characterBuffer, gx, gy,
            lighting.totalIntensity.coerceAtLeast(minLight),
            (lighting.colorR / 255f).coerceAtLeast(0.45f),
            (lighting.colorG / 255f).coerceAtLeast(0.45f),
            (lighting.colorB / 255f).coerceAtLeast(0.45f))

    private fun renderIsoTileGl(
        tile: TileType, gridX: Int, gridY: Int, centerX: Float, centerY: Float,
        camX: Float, camY: Float, zoom: Float, lighting: TileLighting,
        isSelected: Boolean, animTime: Float, palette: Int
    ) {
        // Positions are cell centers; the inverse projection selects their containing cell.
        val gx = gridX + 0.5f
        val gy = gridY + 0.5f
        val (x, y) = characterBuffer.gridToIso(gx, gy, 0f, centerX, centerY, camX, camY, zoom)
        val margin = (80f * zoom).coerceAtLeast(80f)
        if (x < -margin || x > surfaceWidth + margin || y < -margin || y > surfaceHeight + margin) return

        val hw = AsciiCharacterBuffer.TILE_WIDTH * 0.5f * zoom
        val hh = AsciiCharacterBuffer.TILE_HEIGHT * 0.5f * zoom
        val art = worldArt(gx, gy, lighting)
        val theme = IndustrialZoneArt.fromZoneId(currentSnapshot.zoneId)
        if (tile == TileType.WALL) {
            art.wall(x, y, hw, hh, AsciiCharacterBuffer.WALL_HEIGHT * zoom, isSelected, theme)
            return
        }

        // Each ground slab is bounded by its four projected grid corners.
        val variation = (gridX * 31 + gridY * 17) and 3
        val floorColor = if (variation < 2) theme.floor else theme.floorAlt
        art.diamond(x, y, hw, hh, if (isSelected) 0xE4BB60 else theme.seam)
        art.materialDiamond(x, y, hw - 1.8f * zoom, hh - 1f * zoom,
            floorColor, theme.floorDetail, theme.floorMask)
        when (tile) {
            TileType.FLOOR -> {
                // A subtle ground-plane engagement mark.
                val dx = gx - camX
                val dy = gy - camY
                val dist2 = dx * dx + dy * dy
                if (dist2 in 10.3f..14.5f) {
                    art.glyph(x, y - 2f * zoom, 5f * zoom, 4f * zoom, '.', 0x71B8B1, 0.7f)
                }
            }
            TileType.TOXIC_POOL -> {
                art.diamond(x, y, hw * 0.90f, hh * 0.87f, 0x163B2A)
                art.materialDiamond(x, y, hw * 0.75f, hh * 0.66f, 0x37844D, 0x78B259, IndustrialSprites.RIPPLE)
                val pulse = sin(animTime * 4f + gridX + gridY) * 0.2f + 0.8f
                art.glyph(x, y + 2f * zoom, 19f * zoom, 9f * zoom, '~', 0x9BE86A, pulse, true)
            }
            TileType.EXTRACTION_LIFT -> {
                art.materialDiamond(x, y, hw * 0.91f, hh * 0.89f, 0xBA8B38, 0x2B3031, IndustrialSprites.CAUTION)
                art.diamond(x, y, hw * 0.73f, hh * 0.67f, 0x303F47)
                art.glyph(x, y + 3f * zoom, 11f * zoom, 14f * zoom, '^', 0xFAD476, 1f, true)
            }
            TileType.DOOR -> {
                // The open frame follows the actual wall axis. Bright amber floor remains
                // visible even when the neighboring walls partly obscure the vertical frame.
                val grid = currentSnapshot.mapGrid
                fun wallAt(c: Int, r: Int) = grid.getOrNull(r)?.getOrNull(c) == TileType.WALL
                val eastWestPassage = wallAt(gridX, gridY - 1) && wallAt(gridX, gridY + 1)
                val sx = hw * 0.70f
                val sy = hh * (if (eastWestPassage) -0.70f else 0.70f)
                val h = 30f * zoom
                val ax = x - sx
                val ay = y - sy
                val bx = x + sx
                val by = y + sy
                art.diamond(x, y, hw * 0.90f, hh * 0.82f, 0xB98A3E)
                art.diamond(x, y, hw * 0.69f, hh * 0.60f, 0x33474B)
                art.rect(ax, ay - h / 2f, 2.6f * zoom, h / 2f, 0xA77C40)
                art.rect(bx, by - h / 2f, 2.6f * zoom, h / 2f, 0xC69D57)
                art.face(ax - 2f * zoom, ay - h, bx + 2f * zoom, by - h,
                    bx + 2f * zoom, by - h + 4f * zoom, ax - 2f * zoom, ay - h + 4f * zoom, 0xD6B568)
                art.rect(bx, by - h + 5f * zoom, 2f * zoom, 2f * zoom, 0xF5D882)
            }
            TileType.INTERACTIVE -> {
                val prop = currentSnapshot.interactiveObjects[gridX to gridY]
                val glyph = when (prop?.type) {
                    InteractiveObjectType.TERMINAL -> IndustrialSprites.CONSOLE
                    InteractiveObjectType.LOCKER -> IndustrialSprites.SUPPLIES
                    InteractiveObjectType.SWITCH -> IndustrialSprites.BREAKER
                    InteractiveObjectType.BEACON -> IndustrialSprites.RESCUE
                    InteractiveObjectType.MERCHANT -> IndustrialSprites.MARKET
                    InteractiveObjectType.ZONE_EXIT -> IndustrialSprites.TRANSIT
                    null -> IndustrialSprites.CONSOLE
                }
                art.diamond(x, y, hw * 0.59f, hh * 0.60f, 0x151E24)
                art.sprite(x, y - 17f * zoom, 18f * zoom, 19f * zoom, glyph)
                // Small status lamp preserves the distinction without repainting the sprite.
                val lamp = when {
                    prop?.locked == true -> 0xF1CB66
                    prop?.isUsed == true -> 0x829494
                    else -> 0x78D7C8
                }
                art.rect(x + 12f * zoom, y - 4f * zoom, 2f * zoom, 1.5f * zoom, lamp)
            }
            TileType.WALL -> Unit
        }
    }

    private fun renderPlayerGl(
        player: Player, centerX: Float, centerY: Float, zoom: Float,
        lighting: TileLighting, animTime: Float, palette: Int
    ) {
        val (x, y) = characterBuffer.gridToIso(player.x, player.y, 0f, centerX, centerY, player.x, player.y, zoom)
        val art = worldArt(player.x, player.y, lighting, 1.1f)
        art.diamond(x, y, 17f * zoom, 7f * zoom, 0x0F171A, 0.84f)
        art.sprite(x, y - 19f * zoom, 17f * zoom, 21f * zoom, IndustrialSprites.EXPLORER)

        // A small directional marker on the current tile shows torch heading without covering equipment.
        val rad = Math.toRadians(player.angleDegrees.toDouble())
        val (fx, fy) = characterBuffer.gridToIso(player.x + sin(rad).toFloat() * 0.4f,
            player.y - cos(rad).toFloat() * 0.4f, 0f, centerX, centerY, player.x, player.y, zoom)
        art.diamond(fx, fy + 4f * zoom, 3f * zoom, 1.5f * zoom, 0x8DECE0, 0.9f)
    }

    private fun renderEnemyGl(
        enemy: Enemy, centerX: Float, centerY: Float, camX: Float, camY: Float,
        zoom: Float, lighting: TileLighting, isSelected: Boolean, animTime: Float, palette: Int
    ) {
        val (x, y) = characterBuffer.gridToIso(enemy.x, enemy.y, 0f, centerX, centerY, camX, camY, zoom)
        val margin = (60f * zoom).coerceAtLeast(60f)
        if (x < -margin || x > surfaceWidth + margin || y < -margin || y > surfaceHeight + margin) return
        val art = worldArt(enemy.x, enemy.y, lighting, 0.85f)
        art.diamond(x, y, 17f * zoom, 7f * zoom, if (isSelected) 0xBC903D else 0x15191C, 0.9f)
        val sprite = IndustrialSprites.enemyGlyph(enemy.id, enemy.isAlly)
        val drone = sprite == IndustrialSprites.DRONE
        val bob = if (drone) sin(animTime * 3f) * 2f * zoom else 0f
        art.sprite(x, y - (if (drone) 24f else 19f) * zoom + bob,
            (if (sprite == IndustrialSprites.MUTANT || drone) 20f else 17f) * zoom,
            21f * zoom, sprite)
        val health = (enemy.hp.toFloat() / enemy.maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
        if (health < 1f || isSelected) {
            val width = 28f * zoom
            val barY = y - 39f * zoom
            art.rect(x, barY, width * 0.5f, 2.5f * zoom, 0x182128)
            val fillWidth = width * health
            if (fillWidth > 0f) art.rect(x - width * 0.5f + fillWidth * 0.5f, barY,
                fillWidth * 0.5f, 1.5f * zoom, if (health > 0.4f) 0x79CB83 else 0xE27954)
        }
    }

    private fun getPaletteClearColor(paletteIndex: Int): Triple<Float, Float, Float> {
        return when (paletteIndex) {
            1 -> Triple(0.04f, 0.05f, 0.08f) // ANSI 256
            2 -> Triple(0.0f, 0.0f, 0.0f)     // ANSI 16
            3 -> Triple(0.01f, 0.04f, 0.02f) // Phosphor Green
            4 -> Triple(0.05f, 0.03f, 0.01f) // Amber
            5 -> Triple(0.01f, 0.03f, 0.06f) // Cyan
            6 -> Triple(0.0f, 0.03f, 0.01f)  // Matrix
            else -> Triple(0.03f, 0.04f, 0.05f) // HDR Dark Wasteland
        }
    }

    fun release() {
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        if (fontAtlasTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(fontAtlasTextureId), 0)
            fontAtlasTextureId = 0
        }
        if (subPixelAtlasTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(subPixelAtlasTextureId), 0)
            subPixelAtlasTextureId = 0
        }
        dynamicLightMapSystem.release()
        mesh3dRenderer.release()
    }
}
