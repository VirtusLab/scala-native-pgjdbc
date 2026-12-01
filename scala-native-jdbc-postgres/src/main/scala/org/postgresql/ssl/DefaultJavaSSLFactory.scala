/*
 * Copyright (c) 2017, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import java.util.Properties
import javax.net.ssl.SSLSocketFactory

/** Socket factory that uses Java's default truststore to validate server certificate. Note: it
  * always validates server certificate, so it might result to downgrade to non-encrypted connection
  * when default truststore lacks certificates to validate server.
  */
class DefaultJavaSSLFactory(info: Properties) extends WrappedFactory {
  factory = SSLSocketFactory.getDefault().asInstanceOf[SSLSocketFactory]
}
