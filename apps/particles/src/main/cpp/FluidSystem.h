#ifndef FLUID_SYSTEM_H
#define FLUID_SYSTEM_H

#include <vector>
#include <cmath>

struct Vec2 {
    float x, y;
    Vec2(float x = 0, float y = 0) : x(x), y(y) {}
    Vec2 operator+(const Vec2& v) const { return Vec2(x + v.x, y + v.y); }
    Vec2 operator-(const Vec2& v) const { return Vec2(x - v.x, y - v.y); }
    Vec2 operator*(float s) const { return Vec2(x * s, y * s); }
    Vec2 operator/(float s) const { return Vec2(x / s, y / s); }
    Vec2& operator+=(const Vec2& v) { x += v.x; y += v.y; return *this; }
};

inline float dot(const Vec2& v1, const Vec2& v2) { return v1.x * v2.x + v1.y * v2.y; }
inline float length(const Vec2& v) { return std::sqrt(dot(v, v)); }
inline Vec2 normalize(const Vec2& v) { float l = length(v); return l > 0 ? v / l : Vec2(); }

struct Particle {
    Vec2 position;
    Vec2 velocity;
    Vec2 force;
    float density;
    float pressure;

    Particle(float x, float y) : position(x, y), velocity(0, 0), force(0, 0), density(0), pressure(0) {}
};

class FluidSystem {
public:
    FluidSystem(int count, float width, float height);
    void update(float dt);
    void setBounds(float w, float h);
    void setParticleCount(int count);
    void setInteraction(int id, float x, float y, bool active);
    void setInteractionType(bool repulsive) { interactionRepulsive = repulsive; }
    void setCutout(float left, float top, float right, float bottom) {
        cutoutLeft = left;
        cutoutTop = top;
        cutoutRight = right;
        cutoutBottom = bottom;
        cutoutActive = right > left && bottom > top;
    }
    void setQuality(int level) { subSteps = level; }
    void setGravity(float x, float y) { gravityVector = Vec2(x, y); }
    void setViscosity(float v) { viscosity = v; }
    const std::vector<Particle>& getParticles() const { return particles; }

private:
    void updateGrid();
    void computeDensityPressure(int start, int end);
    void computeForces(int start, int end);
    void integrate(float dt, int start, int end);
    void applyInteractionForces();
    void applyCutoutObstacle();

    // Display cutout, in view pixels. The sim treats it as a wall so the fluid
    // flows around the camera hole instead of piling into it.
    float cutoutLeft = 0.0f, cutoutTop = 0.0f, cutoutRight = 0.0f, cutoutBottom = 0.0f;
    bool cutoutActive = false;

    struct Interaction {
        float x, y;
        bool active = false;
    };
    std::vector<Interaction> interactions;

    // SPH Constants - Move up so they are initialized before grid
    const float REST_DENSITY = 300.0f;
    const float GAS_CONSTANT = 2000.0f;
    const float H = 16.0f; // Kernel radius
    const float HSQ = H * H;
    const float MASS = 65.0f;
    float viscosity = 250.0f;
    const float DT = 0.0008f;
    Vec2 gravityVector = Vec2(0.0f, 12000.0f);

    // Smoothing Kernels
    const float POLY6 = 315.0f / (64.0f * M_PI * std::pow(H, 9));
    const float SPIKY_GRAD = -45.0f / (M_PI * std::pow(H, 6));
    const float VISC_LAP = 45.0f / (M_PI * std::pow(H, 6));

    std::vector<Particle> particles;
    float width, height;
    bool interactionRepulsive = true;
    int subSteps = 4; // Default to Medium

    // Grid for spatial partitioning
    std::vector<int> head;
    std::vector<int> next;
    int gridWidth, gridHeight;
    float cellSize;

    int numThreads;
};

#endif // FLUID_SYSTEM_H
