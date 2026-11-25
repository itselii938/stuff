package com.yilai.stuff.e2e.support

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class E2eTier(val tier: Int) {
    companion object {
        const val TIER_1 = 1
        const val TIER_2 = 2
        const val TIER_3 = 3
        const val TIER_4 = 4
    }
}
