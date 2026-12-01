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
    width = w;
    height = h;
    gridWidth = static_cast<int>(ceil(width / cellSize));
    gridHeight = static_cast<int>(ceil(height / cellSize));
    head.resize(gridWidth * gridHeight);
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

    // Inflate a little so the fluid keeps clear of the physical hole rather than
    // hugging its rim.
    const float PAD = 10.0f;
    const float left = cutoutLeft - PAD;
    const float top = cutoutTop - PAD;
    const float right = cutoutRight + PAD;
    const float bottom = cutoutBottom + PAD;

    for (auto& p : particles) {
        if (p.position.x <= left || p.position.x >= right) continue;
        if (p.position.y <= top || p.position.y >= bottom) continue;

        // Eject through the nearest edge, so it reads as flow around an island.
        const float dl = p.position.x - left;
        const float dr = right - p.position.x;
        const float dt = p.position.y - top;
        const float db = bottom - p.position.y;
        const float nearest = std::min(std::min(dl, dr), std::min(dt, db));

        if (nearest == dl) {
            p.position.x = left;
            p.velocity.x = -std::abs(p.velocity.x) * 0.35f;
        } else if (nearest == dr) {
            p.position.x = right;
            p.velocity.x = std::abs(p.velocity.x) * 0.35f;
        } else if (nearest == dt) {
            p.position.y = top;
            p.velocity.y = -std::abs(p.velocity.y) * 0.35f;
        } else {
            p.position.y = bottom;
            p.velocity.y = std::abs(p.velocity.y) * 0.35f;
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

                            // Pressure force
                            pressureForce += normR * -1.0f * MASS * (p_i.pressure + p_j.pressure) / (2.0f * p_j.density) * SPIKY_GRAD * diff * diff;
                            // Viscosity force
                            viscosityForce += (p_j.velocity - p_i.velocity) * viscosity * MASS / p_j.density * VISC_LAP * diff;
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
