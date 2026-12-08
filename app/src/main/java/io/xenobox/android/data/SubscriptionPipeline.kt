package io.xenobox.android.data

import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.ktx.Logs

/**
 * Post-update pipeline for subscriptions that opted in
 * (`SubscriptionBean.postUpdatePipeline`, default off):
 *
 * 1. Batch test every profile (URL Test with the TCPing pre-screen).
 * 2. Delete profiles whose test failed (timeout or error). A profile that
 *    was never tested (status 0) is kept: absence of a result is not proof
 *    that the node is dead.
 * 3. Rewrite the stored order by measured delay, fastest first; anything
 *    without a successful result sinks to the bottom.
 *
 * Provider "information" entries (remaining-traffic / expiry notices that
 * some subscriptions ship as fake nodes) are excluded from testing and
 * deletion and keep their leading positions: they carry the quota text the
 * configuration page displays, so deleting them would destroy information,
 * not clean up dead nodes.
 */
object SubscriptionPipeline {

    suspend fun run(groupId: Long) {
        val dao = SagerDatabase.proxyDao
        val all = dao.getByGroup(groupId)
        if (all.isEmpty()) return

        val (information, testable) = all.partition { isInformation(it) }
        Logs.d("Post-update pipeline for group $groupId: ${testable.size} testable, ${information.size} information entries skipped")

        if (testable.isNotEmpty()) {
            GroupTester.testProfiles(testable, url = true) { _, _ -> }
        }

        val tested = dao.getByGroup(groupId).associateBy { it.id }
        var deleted = 0
        for (entity in testable) {
            val status = tested[entity.id]?.status ?: entity.status
            if (status != 0 && status != 1) {
                ProfileManager.deleteProfile(groupId, entity.id)
                deleted++
            }
        }
        if (deleted > 0) Logs.d("Post-update pipeline removed $deleted failed profiles from group $groupId")

        // Re-read after deletions: ProfileManager may have rearranged the
        // group while deleting, so the final order is written last and wins.
        val remaining = dao.getByGroup(groupId)
        val remainingInfo = remaining.filter { isInformation(it) }
        val remainingNodes = remaining.filterNot { isInformation(it) }
        val sortedNodes = remainingNodes.sortedWith(
            compareBy<ProxyEntity> { entity ->
                if (entity.status == 1) entity.ping else Int.MAX_VALUE
            }.thenBy { it.userOrder }.thenBy { it.id }
        )
        val reordered = remainingInfo + sortedNodes
        reordered.forEachIndexed { index, entity -> entity.userOrder = (index + 1).toLong() }
        if (reordered.isNotEmpty()) dao.updateProxy(reordered)
        GroupManager.postReload(groupId)
    }

    private fun isInformation(entity: ProxyEntity): Boolean = runCatching {
        SubscriptionQuota.isInformationName(entity.displayName())
    }.getOrDefault(false)
}
