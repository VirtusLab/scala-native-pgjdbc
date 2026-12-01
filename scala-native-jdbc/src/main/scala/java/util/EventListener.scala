/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util

/** `java.util.EventListener` for Scala Native, whose javalib (checked 0.5.12) does not have it although
  * `javax.sql.ConnectionEventListener` and `javax.sql.StatementEventListener` extend it (pgjdbc's
  * `PGPoolingDataSource` registers one). Written from the Java SE 17 API specification: a tagging
  * interface that all event listener interfaces must extend; it declares no methods.
  */
trait EventListener
