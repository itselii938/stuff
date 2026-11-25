package com.yilai.stuff.e2e.support

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class E2eTierRule : TestRule {

    override fun apply(base: Statement, description: Description): Statement {
        return object : Statement() {
            override fun evaluate() {
                val rawArg = InstrumentationRegistry.getArguments()
                    .getString(ARG_E2E_TIER, DEFAULT_TIER)
                    ?.trim()
                    .orEmpty()
                val allowedTiers = parseAllowedTiers(rawArg)
                val annotation = description.getAnnotation(E2eTier::class.java)
                    ?: description.testClass?.getAnnotation(E2eTier::class.java)

                if (allowedTiers != null && annotation != null && annotation.tier !in allowedTiers) {
                    Assume.assumeTrue(
                        "Skipping tier ${annotation.tier} test for e2e_tier='$rawArg'",
                        false
                    )
                }
                base.evaluate()
            }
        }
    }

    internal fun parseAllowedTiers(rawArg: String): Set<Int>? {
        val normalized = rawArg.trim()
        if (normalized.isEmpty() || normalized.equals(DEFAULT_TIER, ignoreCase = true)) {
            return null
        }
        val tokens = normalized.split(',')
        return buildSet {
            for (rawToken in tokens) {
                val token = rawToken.trim()
                val parsed = token.toIntOrNull()
                    ?: throw IllegalArgumentException(
                        "Invalid e2e_tier token '$token' in '$rawArg'. Expected 'all' or integers in 1..4."
                    )
                if (parsed !in E2eTier.TIER_1..E2eTier.TIER_4) {
                    throw IllegalArgumentException(
                        "Out-of-range e2e_tier '$parsed' in '$rawArg'. Expected 1..4."
                    )
                }
                add(parsed)
            }
        }
    }

    companion object {
        const val ARG_E2E_TIER = "e2e_tier"
        const val DEFAULT_TIER = "all"
    }
}
