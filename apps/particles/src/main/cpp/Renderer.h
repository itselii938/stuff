#ifndef RENDERER_H
#define RENDERER_H

#include <GLES3/gl3.h>
#include <vector>
#include "FluidSystem.h"

class Renderer {
public:
    Renderer();
    ~Renderer();
    void init();
    void resize(int w, int h);
    void render(const std::vector<Particle>& particles);
    void setBackgroundColor(float r, float g, float b) {
        bgColor[0] = r; bgColor[1] = g; bgColor[2] = b;
    }
    void setParticleColor(float r, float g, float b) {
        particleColor[0] = r; particleColor[1] = g; particleColor[2] = b;
    }

private:
    GLuint program;
    GLuint vbo;
    GLint posAttrib;
    GLint colorAttrib;
    GLint projectionUniform;
    GLint colorUniform;

    float width, height;
    float bgColor[3] = {0.0f, 0.0f, 0.0f};
    float particleColor[3] = {0.2f, 0.5f, 1.0f};

    GLuint loadShader(GLenum type, const char* source);
    GLuint createProgram(const char* vs, const char* fs);
};

#endif // RENDERER_H
