/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package java.sql

/** The generic SQL types, as JDK 21's `java.sql.JDBCType`: same constants in the same order (so `ordinal()` and
  * `values()` match), vendor "java.sql", and the `Types` code as vendor type number.
  */
enum JDBCType(private val code: Int) extends Enum[JDBCType] with SQLType {
  case BIT extends JDBCType(Types.BIT)
  case TINYINT extends JDBCType(Types.TINYINT)
  case SMALLINT extends JDBCType(Types.SMALLINT)
  case INTEGER extends JDBCType(Types.INTEGER)
  case BIGINT extends JDBCType(Types.BIGINT)
  case FLOAT extends JDBCType(Types.FLOAT)
  case REAL extends JDBCType(Types.REAL)
  case DOUBLE extends JDBCType(Types.DOUBLE)
  case NUMERIC extends JDBCType(Types.NUMERIC)
  case DECIMAL extends JDBCType(Types.DECIMAL)
  case CHAR extends JDBCType(Types.CHAR)
  case VARCHAR extends JDBCType(Types.VARCHAR)
  case LONGVARCHAR extends JDBCType(Types.LONGVARCHAR)
  case DATE extends JDBCType(Types.DATE)
  case TIME extends JDBCType(Types.TIME)
  case TIMESTAMP extends JDBCType(Types.TIMESTAMP)
  case BINARY extends JDBCType(Types.BINARY)
  case VARBINARY extends JDBCType(Types.VARBINARY)
  case LONGVARBINARY extends JDBCType(Types.LONGVARBINARY)
  case NULL extends JDBCType(Types.NULL)
  case OTHER extends JDBCType(Types.OTHER)
  case JAVA_OBJECT extends JDBCType(Types.JAVA_OBJECT)
  case DISTINCT extends JDBCType(Types.DISTINCT)
  case STRUCT extends JDBCType(Types.STRUCT)
  case ARRAY extends JDBCType(Types.ARRAY)
  case BLOB extends JDBCType(Types.BLOB)
  case CLOB extends JDBCType(Types.CLOB)
  case REF extends JDBCType(Types.REF)
  case DATALINK extends JDBCType(Types.DATALINK)
  case BOOLEAN extends JDBCType(Types.BOOLEAN)
  case ROWID extends JDBCType(Types.ROWID)
  case NCHAR extends JDBCType(Types.NCHAR)
  case NVARCHAR extends JDBCType(Types.NVARCHAR)
  case LONGNVARCHAR extends JDBCType(Types.LONGNVARCHAR)
  case NCLOB extends JDBCType(Types.NCLOB)
  case SQLXML extends JDBCType(Types.SQLXML)
  case REF_CURSOR extends JDBCType(Types.REF_CURSOR)
  case TIME_WITH_TIMEZONE extends JDBCType(Types.TIME_WITH_TIMEZONE)
  case TIMESTAMP_WITH_TIMEZONE extends JDBCType(Types.TIMESTAMP_WITH_TIMEZONE)

  /** The name of this type: the constant's name. */
  def getName(): String = name()

  /** The vendor of this type: "java.sql". */
  def getVendor(): String = "java.sql"

  /** The `Types` code of this type. */
  def getVendorTypeNumber(): Integer = code
}

object JDBCType {

  /** The JDBCType for a `Types` code; throws `IllegalArgumentException` for a code that is not one. */
  def valueOf(`type`: Int): JDBCType = {
    val all = values
    var i = 0
    while (i < all.length) {
      if (all(i).code == `type`) return all(i)
      i += 1
    }
    throw new IllegalArgumentException("Type:" + `type` + " is not a valid Types.java value.")
  }
}
