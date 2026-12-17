package com.example.engine.gl

import android.opengl.GLES20
import android.util.Log

class PbrShaderProgram {
    val programId: Int
    val uMvp: Int
    val uModel: Int
    val uCameraPos: Int
    val uLightDir: Int
    val uTint: Int
    val uMetallic: Int
    val uRoughness: Int
    val uEmissive: Int
    val uFresnelColor: Int
    val uFresnelStrength: Int
    val uFogColor: Int
    val uFogDensity: Int

    init {
        programId = linkProgram(VERTEX_SRC, FRAGMENT_SRC, mapOf(0 to "aPosition", 1 to "aNormal", 2 to "aColor"))
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uModel = GLES20.glGetUniformLocation(programId, "uModel")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uLightDir = GLES20.glGetUniformLocation(programId, "uLightDir")
        uTint = GLES20.glGetUniformLocation(programId, "uTint")
        uMetallic = GLES20.glGetUniformLocation(programId, "uMetallic")
        uRoughness = GLES20.glGetUniformLocation(programId, "uRoughness")
        uEmissive = GLES20.glGetUniformLocation(programId, "uEmissive")
        uFresnelColor = GLES20.glGetUniformLocation(programId, "uFresnelColor")
        uFresnelStrength = GLES20.glGetUniformLocation(programId, "uFresnelStrength")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uFogDensity = GLES20.glGetUniformLocation(programId, "uFogDensity")
    }

    fun release() {
        GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec3 vColor;
            void main() {
                vec4 worldPos = uModel * vec4(aPosition, 1.0);
                vWorldPos = worldPos.xyz;
                vNormal = normalize(mat3(uModel) * aNormal);
                vColor = aColor;
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            varying vec3 vWorldPos;
            varying vec3 vNormal;
            varying vec3 vColor;
            uniform vec3 uCameraPos;
            uniform vec3 uLightDir;
            uniform vec4 uTint;
            uniform float uMetallic;
            uniform float uRoughness;
            uniform float uEmissive;
            uniform vec3 uFresnelColor;
            uniform float uFresnelStrength;
            uniform vec3 uFogColor;
            uniform float uFogDensity;

            void main() {
                vec3 N = normalize(vNormal);
                vec3 V = normalize(uCameraPos - vWorldPos);
                vec3 L = normalize(uLightDir);
                vec3 H = normalize(L + V);

                vec3 albedo = vColor * uTint.rgb;
                float rough = clamp(uRoughness, 0.08, 1.0);
                float metal = clamp(uMetallic, 0.0, 1.0);

                // Sun key light (warm aerospace tint)
                float NdotL = max(dot(N, L), 0.0);
                vec3 sunColor = vec3(1.06, 0.98, 0.86);

                // Cool sky fill light from opposite azimuth
                vec3 fillDir = normalize(vec3(-L.x * 0.8, 0.55, -L.z * 0.8));
                float fillDiff = max(dot(N, fillDir), 0.0) * 0.30;
                vec3 fillColor = vec3(0.32, 0.62, 0.88);

                // Hemisphere ambient
                float hemi = N.y * 0.5 + 0.5;
                vec3 ambient = mix(vec3(0.10, 0.13, 0.18), vec3(0.24, 0.34, 0.46), hemi) * albedo;

                // Physically-inspired Schlick Fresnel + roughness-mapped specular lobe
                vec3 F0 = mix(vec3(0.04), albedo, metal);
                float cosTheta = clamp(dot(H, V), 0.0, 1.0);
                vec3 F = F0 + (1.0 - F0) * pow(1.0 - cosTheta, 5.0);

                float shininess = mix(96.0, 6.0, rough * rough);
                float normFactor = (shininess + 8.0) / 25.1327;
                float specPower = pow(max(dot(N, H), 0.0), shininess) * normFactor * (1.0 - rough * 0.45);
                vec3 specular = F * specPower * sunColor * (0.45 + metal * 0.9);

                // Energy-conserving diffuse
                vec3 kD = (vec3(1.0) - F) * (1.0 - metal * 0.82);
                vec3 diffuse = kD * albedo * (NdotL * sunColor + fillDiff * fillColor);

                // Rim reflection & atmospheric Fresnel halo
                float viewFresnel = pow(1.0 - clamp(dot(N, V), 0.0, 1.0), 3.0);
                vec3 envReflect = mix(vec3(0.08, 0.14, 0.22), vec3(0.45, 0.72, 0.95), hemi);
                vec3 rim = uFresnelColor * viewFresnel * uFresnelStrength + envReflect * viewFresnel * metal * (1.0 - rough) * 0.85;

                vec3 color = ambient + diffuse + specular + rim + albedo * uEmissive;

                // Subtle distance atmospheric fog
                float dist = length(uCameraPos - vWorldPos);
                float fogFactor = clamp(1.0 - exp(-dist * dist * uFogDensity * uFogDensity), 0.0, 0.82);
                color = mix(color, uFogColor, fogFactor);

                // Soft Reinhard tonemap + slight contrast punch
                color = color / (color + vec3(0.72));
                color = pow(max(color, vec3(0.0)), vec3(0.92));
                gl_FragColor = vec4(color, uTint.a);
            }
        """
    }
}

class FlatColorShaderProgram {
    val programId: Int
    val uMvp: Int
    val uColor: Int

    init {
        programId = linkProgram(VERTEX_SRC, FRAGMENT_SRC, mapOf(0 to "aPosition"))
        uMvp = GLES20.glGetUniformLocation(programId, "uMvp")
        uColor = GLES20.glGetUniformLocation(programId, "uColor")
    }

    fun release() {
        GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPosition;
            uniform mat4 uMvp;
            void main() {
                gl_Position = uMvp * vec4(aPosition, 1.0);
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = uColor;
            }
        """
    }
}

class ParticleShaderProgram {
    val programId: Int
    val uViewProj: Int
    val uPointScale: Int

    init {
        programId = linkProgram(VERTEX_SRC, FRAGMENT_SRC, mapOf(0 to "aPosition", 1 to "aColor", 2 to "aSize"))
        uViewProj = GLES20.glGetUniformLocation(programId, "uViewProj")
        uPointScale = GLES20.glGetUniformLocation(programId, "uPointScale")
    }

    fun release() {
        GLES20.glDeleteProgram(programId)
    }

    companion object {
        private const val VERTEX_SRC = """
            attribute vec3 aPosition;
            attribute vec4 aColor;
            attribute float aSize;
            uniform mat4 uViewProj;
            uniform float uPointScale;
            varying vec4 vColor;
            void main() {
                vec4 clip = uViewProj * vec4(aPosition, 1.0);
                gl_Position = clip;
                float dist = max(clip.w, 1.2);
                gl_PointSize = clamp((aSize * uPointScale) / dist, 2.0, 96.0);
                vColor = aColor;
            }
        """

        private const val FRAGMENT_SRC = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                vec2 c = gl_PointCoord - vec2(0.5);
                float r2 = dot(c, c);
                if (r2 > 0.25) discard;
                float alpha = smoothstep(0.25, 0.02, r2) * vColor.a;
                gl_FragColor = vec4(vColor.rgb, alpha);
            }
        """
    }
}

private fun compileShader(type: Int, source: String): Int {
    val shader = GLES20.glCreateShader(type)
    GLES20.glShaderSource(shader, source)
    GLES20.glCompileShader(shader)
    val status = IntArray(1)
    GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
    if (status[0] == 0) {
        Log.e("EngineShader", "Compile error: ${GLES20.glGetShaderInfoLog(shader)}")
        GLES20.glDeleteShader(shader)
        return 0
    }
    return shader
}

private fun linkProgram(vertexSrc: String, fragmentSrc: String, attributes: Map<Int, String>): Int {
    val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
    val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
    val program = GLES20.glCreateProgram()
    GLES20.glAttachShader(program, vs)
    GLES20.glAttachShader(program, fs)
    attributes.forEach { (loc, name) -> GLES20.glBindAttribLocation(program, loc, name) }
    GLES20.glLinkProgram(program)
    val status = IntArray(1)
    GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
    if (status[0] == 0) {
        Log.e("EngineShader", "Link error: ${GLES20.glGetProgramInfoLog(program)}")
    }
    GLES20.glDeleteShader(vs)
    GLES20.glDeleteShader(fs)
    return program
}
