/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

import java.sql.*

abstract class BaseTest extends munit.FunSuite:
  val conn: FunFixture[Connection] = FunFixture[Connection](
    setup = _ => TestUtil.openDB(),
    teardown = c => TestUtil.closeDB(c)
  )
