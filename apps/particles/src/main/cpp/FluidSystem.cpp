#include "FluidSystem.h"
#include <algorithm>
#include <cmath>
#include <thread>
#include <vector>

FluidSystem::FluidSystem(int count, float width, float height) : width(width), height(height), cellSize(H),
    gridWidth(0), gridHeight(0) {
    numThreads = static_cast<int>(std::thread::hardware_concurrency());
    if (numThreads <= 0) numThreads = 2;

    interactions.resize(10); // Support up to 10 pointers

    setParticleCount(count);
    setBounds(width, height);
}

void FluidSystem::setBounds(float w, float h) {
    width = std::max(1.0f, w);
    height = std::max(1.0f, h);
    gridWidth = std::max(1, static_cast<int>(ceil(width / cellSize)));
    gridHeight = std::max(1, static_cast<int>(ceil(height / cellSize)));
    head.resize(static_cast<size_t>(gridWidth) * static_cast<size_t>(gridHeight), -1);
}

void FluidSystem::setParticleCount(int count) {
    particles.clear();
    for (int i = 0; i < count; ++i) {
        float x = width / 4.0f + (static_cast<float>(rand()) / static_cast<float>(RAND_MAX)) * (width / 2.0f);
        float y = height / 4.0f + (static_cast<float>(rand()) / static_cast<float>(RAND_MAX)) * (height / 2.0f);
        particles.emplace_back(x, y);
    }
    next.resize(count);
}

void FluidSystem::updateGrid() {
    std::fill(head.begin(), head.end(), -1);
    for (int i = 0; i < static_cast<int>(particles.size()); ++i) {
        int gx = std::max(0, std::min(gridWidth - 1, static_cast<int>(particles[i].position.x / cellSize)));
        int gy = std::max(0, std::min(gridHeight - 1, static_cast<int>(particles[i].position.y / cellSize)));
        int cellIdx = gy * gridWidth + gx;
        next[i] = head[cellIdx];
        head[cellIdx] = i;
    }
}

void FluidSystem::update(float dt) {
    const float currentDT = DT / static_cast<float>(subSteps);
    for (int s = 0; s < subSteps; ++s) {
        updateGrid();

        auto runParallel = [&](auto task) {
            std::vector<std::thread> threads;
            int totalParticles = static_cast<int>(particles.size());
            int chunkSize = totalParticles / numThreads;
            for (int i = 0; i < numThreads; ++i) {
                int start = i * chunkSize;
                int end = (i == numThreads - 1) ? totalParticles : (i + 1) * chunkSize;
                if (start < end) {
                    threads.emplace_back(task, start, end);
                }
            }
            for (auto& t : threads) t.join();
        };

        runParallel([this](int start, int end) { computeDensityPressure(start, end); });
        runParallel([this](int start, int end) { computeForces(start, end); });

        applyInteractionForces();

        runParallel([this, currentDT](int start, int end) { integrate(currentDT, start, end); });

        applyCutoutObstacle();
    }
}

void FluidSystem::applyCutoutObstacle() {
    if (!cutoutActive) return;

    // Model the camera cutout as a rounded pill/circle (matches punch-holes & pill notches)
    // inflated slightly so particles flow cleanly around the physical bezel instead of clipping it.
    const float PAD = 14.0f;
    const float cx = 0.5f * (cutoutLeft + cutoutRight);
    const float cy = 0.5f * (cutoutTop + cutoutBottom);
    const float halfW = 0.5f * (cutoutRight - cutoutLeft);
    const float halfH = 0.5f * (cutoutBottom - cutoutTop);
    const float cornerR = std::min(halfW, halfH);
    const float innerHalfW = std::max(0.0f, halfW - cornerR);
    const float innerHalfH = std::max(0.0f, halfH - cornerR);
    const float solidR = cornerR + PAD;
    const float pushR = solidR + 12.0f;

    for (auto& p : particles) {
        // Signed distance to rounded rectangle (pill/circle)
        float dx = p.position.x - cx;
        float dy = p.position.y - cy;
        float clampedX = std::max(-innerHalfW, std::min(innerHalfW, dx));
        float clampedY = std::max(-innerHalfH, std::min(innerHalfH, dy));
        float rx = dx - clampedX;
        float ry = dy - clampedY;
        float dist = std::sqrt(rx * rx + ry * ry);

        if (dist >= pushR) continue;

        float nx, ny;
        if (dist > 0.001f) {
            nx = rx / dist;
            ny = ry / dist;
        } else {
            // Particle landed right on the inner spine; push downward/outward
            nx = (dx >= 0.0f) ? 1.0f : -1.0f;
            ny = 1.0f;
            float inv = 1.0f / std::sqrt(nx * nx + ny * ny);
            nx *= inv;
            ny *= inv;
        }

        if (dist < solidR) {
            // Hard boundary ejection + slip tangent so fluid flows around the cutout smoothly
            p.position.x = cx + clampedX + nx * solidR;
            p.position.y = cy + clampedY + ny * solidR;
            float vn = p.velocity.x * nx + p.velocity.y * ny;
            if (vn < 0.0f) {
                p.velocity.x -= 1.35f * vn * nx;
                p.velocity.y -= 1.35f * vn * ny;
            }
        } else {
            // Gentle cushion just outside the rim to deflect approaching particles around the curve
            float t = (pushR - dist) / (pushR - solidR);
            p.velocity.x += nx * t * 18.0f;
            p.velocity.y += ny * t * 18.0f;
        }
    }
}

void FluidSystem::computeDensityPressure(int start, int end) {
    for (int i = start; i < end; ++i) {
        auto& p_i = particles[i];
        p_i.density = 0.0f;

        int gx = static_cast<int>(p_i.position.x / cellSize);
        int gy = static_cast<int>(p_i.position.y / cellSize);

        for (int ny = std::max(0, gy - 1); ny <= std::min(gridHeight - 1, gy + 1); ++ny) {
            for (int nx = std::max(0, gx - 1); nx <= std::min(gridWidth - 1, gx + 1); ++nx) {
                int neighborIndex = head[ny * gridWidth + nx];
                while (neighborIndex != -1) {
                    const auto& p_j = particles[neighborIndex];
                    Vec2 r = p_j.position - p_i.position;
                    float r2 = dot(r, r);
                    if (r2 < HSQ) {
                        float diff = HSQ - r2;
                        p_i.density += MASS * POLY6 * diff * diff * diff;
                    }
                    neighborIndex = next[neighborIndex];
                }
            }
        }
        p_i.pressure = GAS_CONSTANT * (p_i.density - REST_DENSITY);
    }
}

void FluidSystem::computeForces(int start, int end) {
    for (int i = start; i < end; ++i) {
        auto& p_i = particles[i];
        Vec2 pressureForce(0.0f, 0.0f);
        Vec2 viscosityForce(0.0f, 0.0f);

        int gx = static_cast<int>(p_i.position.x / cellSize);
        int gy = static_cast<int>(p_i.position.y / cellSize);

        for (int ny = std::max(0, gy - 1); ny <= std::min(gridHeight - 1, gy + 1); ++ny) {
            for (int nx = std::max(0, gx - 1); nx <= std::min(gridWidth - 1, gx + 1); ++nx) {
                int neighborIndex = head[ny * gridWidth + nx];
                while (neighborIndex != -1) {
                    if (i != neighborIndex) {
                        const auto& p_j = particles[neighborIndex];

                        Vec2 r = p_j.position - p_i.position;
                        float dist = length(r);

                        if (dist < H && dist > 0.001f) {
                            float diff = H - dist;
                            float invDist = 1.0f / dist;
                            Vec2 normR = r * invDist;
                            float safeDensity = std::max(p_j.density, 0.1f);

                            // Pressure force
                            pressureForce += normR * -1.0f * MASS * (p_i.pressure + p_j.pressure) / (2.0f * safeDensity) * SPIKY_GRAD * diff * diff;
                            // Viscosity force
                            viscosityForce += (p_j.velocity - p_i.velocity) * viscosity * MASS / safeDensity * VISC_LAP * diff;
                        }
                    }
                    neighborIndex = next[neighborIndex];
                }
            }
        }
        p_i.force = pressureForce + viscosityForce + gravityVector * p_i.density;
    }
}

void FluidSystem::integrate(float dt, int start, int end) {
    const float PADDING = 20.0f;
    for (int i = start; i < end; ++i) {
        auto& p = particles[i];
        float density = std::max(p.density, 0.1f);
        p.velocity += p.force / density * dt;
        p.position += p.velocity * dt;

        if (p.position.x < PADDING) {
            p.position.x = PADDING;
            p.velocity.x *= -0.5f;
        } else if (p.position.x > width - PADDING) {
            p.position.x = width - PADDING;
            p.velocity.x *= -0.5f;
        }

        if (p.position.y < PADDING) {
            p.position.y = PADDING;
            p.velocity.y *= -0.5f;
        } else if (p.position.y > height - PADDING) {
            p.position.y = height - PADDING;
            p.velocity.y *= -0.5f;
        }
    }
}

void FluidSystem::setInteraction(int id, float x, float y, bool active) {
    if (id >= 0 && id < static_cast<int>(interactions.size())) {
        interactions[id].x = x;
        interactions[id].y = y;
        interactions[id].active = active;
    }
}

void FluidSystem::applyInteractionForces() {
    const float INTERACTION_RADIUS = 100.0f;
    const float INTERACTION_STRENGTH = 100000.0f;

    for (const auto& inter : interactions) {
        if (!inter.active) continue;

        Vec2 touchPos(inter.x, inter.y);
        for (auto& p : particles) {
            Vec2 r = p.position - touchPos;
            float dist = length(r);
            if (dist < INTERACTION_RADIUS && dist > 0.01f) {
                Vec2 force = normalize(r) * (INTERACTION_STRENGTH * (1.0f - dist / INTERACTION_RADIUS));
                if (!interactionRepulsive) {
                    force = force * -1.0f;
                }
                p.force += force;
            }
        }
    }
}
