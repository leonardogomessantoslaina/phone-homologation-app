package com.homologcert.app.engine

import com.homologcert.app.model.FinalVerdict
import com.homologcert.app.model.HomologationProfile
import com.homologcert.app.model.TestDomain
import com.homologcert.app.model.TestResult
import com.homologcert.app.model.TestStatus

data class ScoringOutcome(
    val overallScore: Int,
    val securityScore: Int,
    val verdict: FinalVerdict,
    val blockers: List<String>
)

object ProfileScoringEngine {

    fun evaluate(profile: HomologationProfile, results: List<TestResult>): ScoringOutcome {
        val evaluated = results.filter { it.status != TestStatus.PENDING && it.status != TestStatus.NOT_SUPPORTED }
        if (evaluated.isEmpty()) {
            return ScoringOutcome(0, 0, FinalVerdict.INCOMPLETE, emptyList())
        }

        fun scoreOf(list: List<TestResult>): Int {
            if (list.isEmpty()) return 0
            val pts: Int = list.sumOf { item ->
                val v: Int = when (item.status) {
                    TestStatus.PASS -> 100
                    TestStatus.WARN -> 60
                    TestStatus.FAIL -> 0
                    else -> 0
                }
                v
            }
            return (pts / list.size).coerceIn(0, 100)
        }

        val overall = scoreOf(evaluated)
        val secResults = evaluated.filter { it.domain == TestDomain.SECURITY }
        val securityScore = scoreOf(secResults)

        val blockers = mutableListOf<String>()
        for (res in evaluated) {
            if (res.status == TestStatus.FAIL && profile in res.criticalForProfiles) {
                blockers += "${res.name}: ${res.value}"
            }
            if (profile.requireWidevineL1 && res.id == "sec_widevine_drm" && res.status != TestStatus.PASS) {
                blockers += "Widevine L1 obrigatório para ${profile.title} (${res.value})"
            }
            if (profile.requireLockedBootloader && res.id == "sec_bootloader_vb" && res.status == TestStatus.FAIL) {
                blockers += "Bootloader desbloqueado impede aprovação em ${profile.title}"
            }
            if (profile.requireNoRoot && res.id == "sec_root_magisk" && res.status == TestStatus.FAIL) {
                blockers += "Dispositivo com Root/Magisk reprovado em ${profile.title}"
            }
        }

        val distinctBlockers = blockers.distinct()
        val hasAnyFail = evaluated.any { it.status == TestStatus.FAIL }
        val hasAnyWarn = evaluated.any { it.status == TestStatus.WARN }

        val verdict = when {
            distinctBlockers.isNotEmpty() -> FinalVerdict.REJECTED
            profile == HomologationProfile.INFOSEC && securityScore < 80 -> FinalVerdict.REJECTED
            overall < 60 -> FinalVerdict.REJECTED
            hasAnyFail || hasAnyWarn || overall < 90 -> FinalVerdict.APPROVED_WITH_REMARKS
            else -> FinalVerdict.APPROVED
        }

        return ScoringOutcome(
            overallScore = overall,
            securityScore = securityScore,
            verdict = verdict,
            blockers = distinctBlockers
        )
    }
}
