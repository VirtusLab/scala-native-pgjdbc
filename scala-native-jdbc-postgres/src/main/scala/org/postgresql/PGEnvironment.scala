/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

/** Environment variables with same meaning as libpq describes. See
  * https://www.postgresql.org/docs/current/libpq-envars.html
  */
enum PGEnvironment(
    private val envName: String,
    private val default: String | Null,
    private val desc: String
) {
  case ORG_POSTGRESQL_PGPASSFILE
      extends PGEnvironment(
        "org.postgresql.pgpassfile",
        null,
        "Specified location of password file."
      )
  case PGPASSFILE
      extends PGEnvironment(
        "PGPASSFILE",
        "pgpass",
        "Specified location of password file."
      )
  case ORG_POSTGRESQL_PGSERVICEFILE
      extends PGEnvironment(
        "org.postgresql.pgservicefile",
        null,
        "Specifies the service resource to resolve connection properties."
      )
  case PGSERVICEFILE
      extends PGEnvironment(
        "PGSERVICEFILE",
        "pg_service.conf",
        "Specifies the service resource to resolve connection properties."
      )
  case PGSYSCONFDIR
      extends PGEnvironment(
        "PGSYSCONFDIR",
        null,
        "Specifies the directory containing the PGSERVICEFILE file"
      )

  def getName(): String = envName
  def getDefaultValue(): String | Null = default
  def getDescription(): String = desc
}

object PGEnvironment {
  private val PROPS_BY_NAME: java.util.Map[String, PGEnvironment] = {
    val map = new java.util.HashMap[String, PGEnvironment]()
    for (prop <- PGEnvironment.values) {
      if (map.put(prop.getName(), prop) != null) {
        throw new IllegalStateException("Duplicate PGProperty name: " + prop.getName())
      }
    }
    map
  }
}
