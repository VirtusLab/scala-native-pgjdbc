/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.PGResultSetMetaData
import org.postgresql.core.{BaseConnection, Field, ServerVersion}
import org.postgresql.util.{Gettable, GettableHashMap, GT, JdbcBlackHole, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{ResultSet, ResultSetMetaData, SQLException, Statement, Types}
import java.util.{HashSet, Set}

/** Initialise for a result with a tuple set and a field descriptor set
  *
  * @param connection the connection to retrieve metadata
  * @param fields the array of field descriptors
  */
class PgResultSetMetaData(
    protected[jdbc] val connection: BaseConnection,
    protected[jdbc] val fields: Array[Field]
) extends ResultSetMetaData
    with PGResultSetMetaData {

  private var fieldInfoFetched: Boolean = false

  @throws[SQLException]
  override def getColumnCount(): Int = {
    fields.length
  }

  /** {@inheritDoc}
    *
    * <p>It is believed that PostgreSQL does not support this feature.
    *
    * @param column the first column is 1, the second is 2...
    * @return true if so
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isAutoIncrement(column: Int): Boolean = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata: FieldMetadata | Null = field.getMetadata()
    metadata != null && metadata.autoIncrement
  }

  /** {@inheritDoc}
    *
    * <p>Does a column's case matter? ASSUMPTION: Any field that is not obviously case insensitive is
    * assumed to be case sensitive
    *
    * @param column the first column is 1, the second is 2...
    * @return true if so
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isCaseSensitive(column: Int): Boolean = {
    val field = getField(column)
    connection.getTypeInfo().isCaseSensitive(field.getOID())
  }

  /** {@inheritDoc}
    *
    * <p>Can the column be used in a WHERE clause? Basically for this, I split the functions into two
    * types: recognised types (which are always useable), and OTHER types (which may or may not be
    * useable). The OTHER types, for now, I will assume they are useable. We should really query the
    * catalog to see if they are useable.
    *
    * @param column the first column is 1, the second is 2...
    * @return true if they can be used in a WHERE clause
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isSearchable(column: Int): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * <p>Is the column a cash value? 6.1 introduced the cash/money type, which haven't been incorporated
    * as of 970414, so I just check the type name for both 'cash' and 'money'
    *
    * @param column the first column is 1, the second is 2...
    * @return true if its a cash column
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isCurrency(column: Int): Boolean = {
    val typeName = getPGType(column)

    "cash".equals(typeName) || "money".equals(typeName)
  }

  @throws[SQLException]
  override def isNullable(column: Int): Int = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata: FieldMetadata | Null = field.getMetadata()
    if (metadata == null) ResultSetMetaData.columnNullable else metadata.nullable
  }

  /** {@inheritDoc}
    *
    * <p>Is the column a signed number? In PostgreSQL, all numbers are signed, so this is trivial.
    * However, strings are not signed (duh!)
    *
    * @param column the first column is 1, the second is 2...
    * @return true if so
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isSigned(column: Int): Boolean = {
    val field = getField(column)
    connection.getTypeInfo().isSigned(field.getOID())
  }

  @throws[SQLException]
  override def getColumnDisplaySize(column: Int): Int = {
    val field = getField(column)
    connection.getTypeInfo().getDisplaySize(field.getOID(), field.getMod())
  }

  @throws[SQLException]
  override def getColumnLabel(column: Int): String = {
    val field = getField(column)
    field.getColumnLabel()
  }

  @throws[SQLException]
  override def getColumnName(column: Int): String = {
    getColumnLabel(column)
  }

  @throws[SQLException]
  override def getBaseColumnName(column: Int): String = {
    val field = getField(column)
    if (field.getTableOid() == 0) {
      return ""
    }
    fetchFieldMetaData()
    val metadata: FieldMetadata | Null = field.getMetadata()
    if (metadata == null) "" else metadata.columnName
  }

  @throws[SQLException]
  override def getSchemaName(column: Int): String = {
    ""
  }

  private def populateFieldsWithMetadata(metadata: Gettable[FieldMetadata.Key, FieldMetadata]): Boolean = {
    var allOk = true
    for (field <- fields) {
      // Java: `continue` when the field already has metadata
      if (field.getMetadata() != null) {
        // No need to update metadata
      } else {
        val fieldMetadata: FieldMetadata | Null =
          metadata.get(new FieldMetadata.Key(field.getTableOid(), field.getPositionInTable()))
        if (fieldMetadata == null) {
          allOk = false
        } else {
          field.setMetadata(fieldMetadata)
        }
      }
    }
    fieldInfoFetched |= allOk
    allOk
  }

  @throws[SQLException]
  private def fetchFieldMetaData(): Unit = {
    if (fieldInfoFetched) {
      return
    }

    if (populateFieldsWithMetadata(connection.getFieldMetadataCache())) {
      return
    }

    val sql = new java.lang.StringBuilder(
      "SELECT c.oid, a.attnum, a.attname, c.relname, n.nspname, "
        + "a.attnotnull OR (t.typtype = 'd' AND t.typnotnull), "
    )

    if (connection.haveMinimumServerVersion(ServerVersion.v10)) {
      sql.append("a.attidentity != '' OR pg_catalog.pg_get_expr(d.adbin, d.adrelid) LIKE '%nextval(%' ")
    } else {
      sql.append("pg_catalog.pg_get_expr(d.adbin, d.adrelid) LIKE '%nextval(%' ")
    }
    sql.append(
      "FROM pg_catalog.pg_class c "
        + "JOIN pg_catalog.pg_namespace n ON (c.relnamespace = n.oid) "
        + "JOIN pg_catalog.pg_attribute a ON (c.oid = a.attrelid) "
        + "JOIN pg_catalog.pg_type t ON (a.atttypid = t.oid) "
        + "LEFT JOIN pg_catalog.pg_attrdef d ON (d.adrelid = a.attrelid AND d.adnum = a.attnum) "
        + "JOIN ("
    )

    // 7.4 servers don't support row IN operations (a,b) IN ((c,d),(e,f))
    // so we've got to fake that with a JOIN here.
    //
    var hasSourceInfo = false
    val oidSet: Set[String] = new HashSet[String]()
    for (field <- fields) {
      // Java: `continue` when the field already has metadata
      if (field.getMetadata() == null) {
        if (hasSourceInfo) {
          sql.append(" UNION ALL ")
        }

        sql.append("SELECT ")
        sql.append(field.getTableOid())
        if (!hasSourceInfo) {
          sql.append(" AS oid ")
        }
        sql.append(", ")
        sql.append(field.getPositionInTable())
        if (!hasSourceInfo) {
          sql.append(" AS attnum")
        }

        if (!hasSourceInfo) {
          hasSourceInfo = true
        }
        oidSet.add(String.valueOf(field.getTableOid()))
      }
    }
    sql.append(") vals ON (c.oid = vals.oid AND a.attnum = vals.attnum) ")

    if (!oidSet.isEmpty()) {
      sql.append("where c.oid in (").append(String.join(",", oidSet)).append(")")
    }

    if (!hasSourceInfo) {
      fieldInfoFetched = true
      return
    }

    val stmt: Statement = connection.createStatement()
    var rs: ResultSet | Null = null
    val md = new GettableHashMap[FieldMetadata.Key, FieldMetadata]()
    try {
      rs = stmt.executeQuery(sql.toString())
      val rs0 = rs.asInstanceOf[ResultSet]
      while (rs0.next()) {
        val table = rs0.getLong(1).toInt
        val column = rs0.getLong(2).toInt
        val columnName: String = castNonNull(rs0.getString(3))
        val tableName: String = castNonNull(rs0.getString(4))
        val schemaName: String = castNonNull(rs0.getString(5))
        val nullable =
          if (rs0.getBoolean(6)) ResultSetMetaData.columnNoNulls else ResultSetMetaData.columnNullable
        val autoIncrement = rs0.getBoolean(7)
        val fieldMetadata =
          new FieldMetadata(columnName, tableName, schemaName, nullable, autoIncrement)
        val key = new FieldMetadata.Key(table, column)
        md.put(key, fieldMetadata)
      }
    } finally {
      JdbcBlackHole.close(rs)
      JdbcBlackHole.close(stmt)
    }
    populateFieldsWithMetadata(md)
    connection.getFieldMetadataCache().putAll(md)
  }

  @throws[SQLException]
  override def getBaseSchemaName(column: Int): String = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata: FieldMetadata | Null = field.getMetadata()
    if (metadata == null) "" else metadata.schemaName
  }

  @throws[SQLException]
  override def getPrecision(column: Int): Int = {
    val field = getField(column)
    connection.getTypeInfo().getPrecision(field.getOID(), field.getMod())
  }

  @throws[SQLException]
  override def getScale(column: Int): Int = {
    val field = getField(column)
    connection.getTypeInfo().getScale(field.getOID(), field.getMod())
  }

  @throws[SQLException]
  override def getTableName(column: Int): String = {
    getBaseTableName(column)
  }

  @throws[SQLException]
  override def getBaseTableName(column: Int): String = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata: FieldMetadata | Null = field.getMetadata()
    if (metadata == null) "" else metadata.tableName
  }

  /** {@inheritDoc}
    *
    * <p>As with getSchemaName(), we can say that if
    * getTableName() returns n/a, then we can too - otherwise, we need to work on it.
    *
    * @param column the first column is 1, the second is 2...
    * @return catalog name, or "" if not applicable
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getCatalogName(column: Int): String = {
    ""
  }

  @throws[SQLException]
  override def getColumnType(column: Int): Int = {
    getSQLType(column)
  }

  @throws[SQLException]
  override def getFormat(column: Int): Int = {
    getField(column).getFormat()
  }

  @throws[SQLException]
  override def getColumnTypeName(column: Int): String = {
    val `type` = getPGType(column)
    if (isAutoIncrement(column)) {
      if ("int4".equals(`type`)) {
        return "serial"
      } else if ("int8".equals(`type`)) {
        return "bigserial"
      } else if ("int2".equals(`type`) && connection.haveMinimumServerVersion(ServerVersion.v9_2)) {
        return "smallserial"
      }
    }

    castNonNull(`type`).asInstanceOf[String]
  }

  /** {@inheritDoc}
    *
    * <p>In reality, we would have to check the GRANT/REVOKE
    * stuff for this to be effective, and I haven't really looked into that yet, so this will get
    * re-visited.
    *
    * @param column the first column is 1, the second is 2, etc.*
    * @return true if so*
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isReadOnly(column: Int): Boolean = {
    false
  }

  /** {@inheritDoc}
    *
    * <p>In reality have to check
    * the GRANT/REVOKE stuff, which I haven't worked with as yet. However, if it isn't ReadOnly, then
    * it is obviously writable.
    *
    * @param column the first column is 1, the second is 2, etc.
    * @return true if so
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isWritable(column: Int): Boolean = {
    !isReadOnly(column)
  }

  /** {@inheritDoc}
    *
    * <p>Hmmm...this is a bad one, since the two
    * preceding functions have not been really defined. I cannot tell is the short answer. I thus
    * return isWritable() just to give us an idea.
    *
    * @param column the first column is 1, the second is 2, etc..
    * @return true if so
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def isDefinitelyWritable(column: Int): Boolean = {
    false
  }

  // ********************************************************
  // END OF PUBLIC INTERFACE
  // ********************************************************

  /** For several routines in this package, we need to convert a columnIndex into a Field[]
    * descriptor. Rather than do the same code several times, here it is.
    *
    * @param columnIndex the first column is 1, the second is 2...
    * @return the Field description
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  protected[jdbc] def getField(columnIndex: Int): Field = {
    if (columnIndex < 1 || columnIndex > fields.length) {
      throw new PSQLException(
        GT.tr(
          "The column index is out of range: {0}, number of columns: {1}.",
          Integer.valueOf(columnIndex),
          Integer.valueOf(fields.length)
        ),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
    fields(columnIndex - 1)
  }

  @throws[SQLException]
  protected[jdbc] def getPGType(columnIndex: Int): String | Null = {
    connection.getTypeInfo().getPGType(getField(columnIndex).getOID())
  }

  @throws[SQLException]
  protected[jdbc] def getSQLType(columnIndex: Int): Int = {
    connection.getTypeInfo().getSQLType(getField(columnIndex).getOID())
  }

  // ** JDBC 2 Extensions **

  // This can hook into our PG_Object mechanism

  @throws[SQLException]
  override def getColumnClassName(column: Int): String = {
    val field = getField(column)
    val result: String | Null = connection.getTypeInfo().getJavaClass(field.getOID())

    if (result != null) {
      return result
    }

    val sqlType = getSQLType(column)
    if (sqlType == Types.ARRAY) {
      "java.sql.Array"
    } else {
      val `type` = getPGType(column)
      if ("unknown".equals(`type`)) {
        return "java.lang.String"
      }
      "java.lang.Object"
    }
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean = {
    iface.isAssignableFrom(getClass())
  }

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this)
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }
}
