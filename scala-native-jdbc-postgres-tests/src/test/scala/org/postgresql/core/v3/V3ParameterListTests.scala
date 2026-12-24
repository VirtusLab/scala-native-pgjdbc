/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3


/** Ported from pgjdbc's core/v3/V3ParameterListTests.java. */
class V3ParameterListTests extends munit.FunSuite {
  private var transferModeRegistry: TypeTransferModeRegistry = null

  override def beforeEach(context: BeforeEach): Unit = {
    transferModeRegistry = new TypeTransferModeRegistry() {
      override def useBinaryForSend(oid: Int): Boolean = false

      override def useBinaryForReceive(oid: Int): Boolean = false
    }
  }

  /**
   * Test to check the merging of two collections of parameters. All elements
   * are kept.
   *
   * @throws SQLException
   *           raised exception if setting parameter fails.
   */
  test("mergeOfParameterLists") {
    val s1SPL = new SimpleParameterList(8, transferModeRegistry)
    s1SPL.setIntParameter(1, 1)
    s1SPL.setIntParameter(2, 2)
    s1SPL.setIntParameter(3, 3)
    s1SPL.setIntParameter(4, 4)

    val s2SPL = new SimpleParameterList(4, transferModeRegistry)
    s2SPL.setIntParameter(1, 5)
    s2SPL.setIntParameter(2, 6)
    s2SPL.setIntParameter(3, 7)
    s2SPL.setIntParameter(4, 8)

    s1SPL.appendAll(s2SPL)
    assertEquals(s1SPL.toString(), "<[('1'::int4) ,('2'::int4) ,('3'::int4) ,('4'::int4) ,('5'::int4) ,('6'::int4) ,('7'::int4) ,('8'::int4)]>", "Expected string representation of values does not match outcome.")
  }
}
