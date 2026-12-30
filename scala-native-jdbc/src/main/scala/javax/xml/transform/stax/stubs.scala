/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.stax

import javax.xml.transform.{Source, Result}

// In the JDK the system id of these two is fixed by the stream or event reader/writer they wrap.
class StAXSource extends Source {
  override def setSystemId(systemId: String): Unit =
    throw new UnsupportedOperationException(
      "StAXSource#setSystemId(systemId) cannot set the system identifier for a StAXSource"
    )
  override def getSystemId(): String = null
}

class StAXResult extends Result {
  override def setSystemId(systemId: String): Unit =
    throw new UnsupportedOperationException(
      "StAXResult#setSystemId(systemId) cannot set the system identifier for a StAXResult"
    )
  override def getSystemId(): String = null
}
