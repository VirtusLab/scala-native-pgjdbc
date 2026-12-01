/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.replication

/** Information returned on replication slot creation.
  *
  * Returned keys of CREATE_REPLICATION_SLOT:
  *   1. slot_name - String => the slot name
  *   2. consistent_point - String => LSN at which we became consistent
  *   3. snapshot_name - String => exported snapshot's name (may be null)
  *   4. output_plugin - String => output plugin (may be null)
  */
final class ReplicationSlotInfo(
    private val slotName: String,
    private val replicationType: ReplicationType,
    private val consistentPoint: LogSequenceNumber,
    private val snapshotName: String | Null,
    private val outputPlugin: String | Null
) {

  /** Replication slot name.
    *
    * @return
    *   the slot name
    */
  def getSlotName(): String = slotName

  /** Replication type of the slot created, might be PHYSICAL or LOGICAL.
    *
    * @return
    *   ReplicationType, PHYSICAL or LOGICAL
    */
  def getReplicationType(): ReplicationType = replicationType

  /** LSN at which we became consistent.
    *
    * @return
    *   LogSequenceNumber with the consistent_point
    */
  def getConsistentPoint(): LogSequenceNumber = consistentPoint

  /** Exported snapshot name at the point of replication slot creation.
    *
    * As long as the exporting transaction remains open, other transactions can
    * import its snapshot, and thereby be guaranteed that they see exactly the
    * same view of the database that the first transaction sees.
    *
    * @return
    *   exported snapshot_name (may be null)
    */
  def getSnapshotName(): String | Null = snapshotName

  /** Output Plugin used on slot creation.
    *
    * @return
    *   output_plugin (may be null)
    */
  def getOutputPlugin(): String | Null = outputPlugin
}
