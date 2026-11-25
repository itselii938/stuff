#include "Renderer.h"
#include <android/log.h>

#define LOG_TAG "FluidRenderer"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

const char* VERTEX_SHADER =
    "#version 300 es\n"
    "in vec2 a_position;\n"
    "uniform mat4 u_projection;\n"
    "void main() {\n"
    "    gl_Position = u_projection * vec4(a_position, 0.0, 1.0);\n"
    "    gl_PointSize = 20.0;\n"
    "}\n";

const char* FRAGMENT_SHADER =
    "#version 300 es\n"
    "precision mediump float;\n"
    "uniform vec3 u_color;\n"
    "out vec4 outColor;\n"
    "void main() {\n"
    "    float dist = length(gl_PointCoord - vec2(0.5));\n"
    "    if (dist > 0.5) discard;\n"
    "    outColor = vec4(u_color, 1.0 - dist * 2.0);\n"
    "}\n";

Renderer::Renderer() : program(0), vbo(0), width(0), height(0) {}

Renderer::~Renderer() {
    if (vbo) glDeleteBuffers(1, &vbo);
    if (program) glDeleteProgram(program);
}

void Renderer::init() {
    program = createProgram(VERTEX_SHADER, FRAGMENT_SHADER);
    posAttrib = glGetAttribLocation(program, "a_position");
    projectionUniform = glGetUniformLocation(program, "u_projection");
    colorUniform = glGetUniformLocation(program, "u_color");

    glGenBuffers(1, &vbo);
    glEnable(GL_BLEND);
    glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
}

void Renderer::resize(int w, int h) {
    width = (float)w;
    height = (float)h;
    glViewport(0, 0, w, h);
}

void Renderer::render(const std::vector<Particle>& particles) {
    glClearColor(bgColor[0], bgColor[1], bgColor[2], 1.0f);
    glClear(GL_COLOR_BUFFER_BIT);

    if (particles.empty()) return;

    glUseProgram(program);

    glUniform3f(colorUniform, particleColor[0], particleColor[1], particleColor[2]);

    // Simple orthographic projection matrix
    float left = 0, right = width, bottom = height, top = 0, near = -1, far = 1;
    float proj[16] = {
        2.0f/(right-left), 0, 0, 0,
        0, 2.0f/(top-bottom), 0, 0,
        0, 0, -2.0f/(far-near), 0,
        -(right+left)/(right-left), -(top+bottom)/(top-bottom), -(far+near)/(far-near), 1
    };
    glUniformMatrix4fv(projectionUniform, 1, GL_FALSE, proj);

    std::vector<float> positions;
    for (const auto& p : particles) {
        positions.push_back(p.position.x);
        positions.push_back(p.position.y);
    }

    glBindBuffer(GL_ARRAY_BUFFER, vbo);
    glBufferData(GL_ARRAY_BUFFER, positions.size() * sizeof(float), positions.data(), GL_STREAM_DRAW);

    glVertexAttribPointer(posAttrib, 2, GL_FLOAT, GL_FALSE, 0, 0);
    glEnableVertexAttribArray(posAttrib);

    glDrawArrays(GL_POINTS, 0, particles.size());
}

GLuint Renderer::loadShader(GLenum type, const char* source) {
    GLuint shader = glCreateShader(type);
    glShaderSource(shader, 1, &source, NULL);
    glCompileShader(shader);
    GLint compiled;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &compiled);
    if (!compiled) {
        GLint infoLen = 0;
        glGetShaderiv(shader, GL_INFO_LOG_LENGTH, &infoLen);
        if (infoLen > 0) {
            char* infoLog = (char*)malloc(sizeof(char) * infoLen);
            glGetShaderInfoLog(shader, infoLen, NULL, infoLog);
            LOGE("Error compiling shader:\n%s\n", infoLog);
            free(infoLog);
        }
        glDeleteShader(shader);
        return 0;
    }
    return shader;
}

GLuint Renderer::createProgram(const char* vs, const char* fs) {
    GLuint vertexShader = loadShader(GL_VERTEX_SHADER, vs);
    GLuint fragmentShader = loadShader(GL_FRAGMENT_SHADER, fs);
    GLuint program = glCreateProgram();
    glAttachShader(program, vertexShader);
    glAttachShader(program, fragmentShader);
    glLinkProgram(program);
    GLint linkStatus;
    glGetProgramiv(program, GL_LINK_STATUS, &linkStatus);
    if (!linkStatus) {
        LOGE("Error linking program");
        glDeleteProgram(program);
        return 0;
    }
    return program;
}
