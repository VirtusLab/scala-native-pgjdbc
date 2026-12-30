/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.naming.spi

import javax.naming.{Context, Name}
import java.util.Hashtable

trait ObjectFactory {
  def getObjectInstance(
      obj: AnyRef,
      name: Name,
      nameCtx: Context,
      environment: Hashtable[?, ?]
  ): AnyRef | Null
}
