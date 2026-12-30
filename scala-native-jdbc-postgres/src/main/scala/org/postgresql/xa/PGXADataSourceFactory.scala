/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.xa

import org.postgresql.ds.common.PGObjectFactory

import java.util.Hashtable

import javax.naming.{Context, Name, Reference}

/** An ObjectFactory implementation for PGXADataSource-objects.
  */
class PGXADataSourceFactory extends PGObjectFactory {

  /*
   * All the other PostgreSQL DataSource use PGObjectFactory directly, but we can't do that with
   * PGXADataSource because referencing PGXADataSource from PGObjectFactory would break
   * "JDBC2 Enterprise" edition build which doesn't include PGXADataSource.
   */

  @throws[Exception]
  override def getObjectInstance(
      obj: AnyRef,
      name: Name,
      nameCtx: Context,
      environment: Hashtable[?, ?]
  ): AnyRef | Null = {
    val ref = obj.asInstanceOf[Reference]
    val className = ref.getClassName()
    if ("org.postgresql.xa.PGXADataSource" == className) {
      loadXADataSource(ref)
    } else {
      null
    }
  }

  private def loadXADataSource(ref: Reference): AnyRef = {
    val ds = new PGXADataSource()
    loadBaseDataSource(ds, ref)
  }
}
