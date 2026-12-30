/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.*
import java.util.Properties
import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.test.util.StrangeProxyServer // pgjdbc internal — will be reimplemented

class ConnectionValidTimeoutTests extends munit.FunSuite:

  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  case class Params(
    networkTimeoutMillis: Int,
    validationTimeoutSeconds: Int,
    expectedMaxValidationTimeMillis: Int
  )

  val params = List(
    Params(500,  1, 600),
    Params(1500, 1, 1100),
    Params(0,    1, 1100),
    Params(500,  0, 600),
  )

  for p <- params do
    test(
      s"isValidRespectsSmallerTimeout(networkTimeout=${p.networkTimeoutMillis}ms, validationTimeout=${p.validationTimeoutSeconds}s, expectedMax=${p.expectedMaxValidationTimeMillis}ms)"
    ) {
      TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v9_4)
      val proxyServer = new StrangeProxyServer(TestUtil.getServer(), TestUtil.getPort().toInt)
      try
        val props = new Properties()
        PGProperty.PG_HOST.set(props, "localhost")
        PGProperty.PG_PORT.set(props, String.valueOf(proxyServer.getServerPort()))
        val conn = TestUtil.openDB("localhost", proxyServer.getServerPort(), props)
        try
          assert(conn.isValid(p.validationTimeoutSeconds))
          conn.setNetworkTimeout(null, p.networkTimeoutMillis)
          assert(conn.isValid(p.validationTimeoutSeconds))
          proxyServer.stopForwardingOlderClients()
          val start = System.currentTimeMillis()
          val result = conn.isValid(p.validationTimeoutSeconds)
          val elapsed = System.currentTimeMillis() - start
          assert(!result)
          assert(
            elapsed <= p.expectedMaxValidationTimeMillis,
            s"Validation should not take longer than ${p.expectedMaxValidationTimeMillis} ms (actual: $elapsed ms)"
          )
        finally
          conn.close()
      finally
        proxyServer.close()
    }
