/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.jdbc

import org.postgresql.PGResultSetMetaData
import org.postgresql.core.{BaseConnection, Field, ServerVersion}
import org.postgresql.util.{
  Gettable,
  GettableHashMap,
  GT,
  JdbcBlackHole,
  PSQLException,
  PSQLState
}

import java.sql.{ResultSet, ResultSetMetaData, SQLException, Statement, Types}
import java.util.HashSet

/** PostgreSQL JDBC ResultSetMetaData implementation.
  *
  * Wave 5.7f Phase C port of
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/jdbc/PgResultSetMetaData.java`.
  */
class PgResultSetMetaData(
    val connection: BaseConnection,
    val fields: Array[Field]
) extends ResultSetMetaData
    with PGResultSetMetaData {

  private var fieldInfoFetched: Boolean = false

  @throws[SQLException]
  override def getColumnCount(): Int = fields.length

  @throws[SQLException]
  override def isAutoIncrement(column: Int): Boolean = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata = field.getMetadata()
    metadata != null && metadata.nn.autoIncrement
  }

  @throws[SQLException]
  override def isCaseSensitive(column: Int): Boolean = {
    val field = getField(column)
    connection.getTypeInfo().isCaseSensitive(field.getOID())
  }

  @throws[SQLException]
  override def isSearchable(column: Int): Boolean = true

  @throws[SQLException]
  override def isCurrency(column: Int): Boolean = {
    val typeName = getPGType(column)
    "cash" == typeName || "money" == typeName
  }

  @throws[SQLException]
  override def isNullable(column: Int): Int = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata = field.getMetadata()
    if (metadata == null) ResultSetMetaData.columnNullable
    else metadata.nn.nullable
  }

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
  override def getColumnName(column: Int): String = getColumnLabel(column)

  @throws[SQLException]
  override def getBaseColumnName(column: Int): String = {
    val field = getField(column)
    if (field.getTableOid() == 0) {
      return ""
    }
    fetchFieldMetaData()
    val metadata = field.getMetadata()
    if (metadata == null) "" else metadata.nn.columnName
  }

  @throws[SQLException]
  override def getSchemaName(column: Int): String = ""

  private def populateFieldsWithMetadata(
      metadata: Gettable[FieldMetadata.Key, FieldMetadata]
  ): Boolean = {
    var allOk = true
    var i = 0
    while (i < fields.length) {
      val field = fields(i)
      if (field.getMetadata() == null) {
        val fieldMetadata = metadata.get(
          new FieldMetadata.Key(field.getTableOid(), field.getPositionInTable())
        )
        if (fieldMetadata == null) {
          allOk = false
        } else {
          field.setMetadata(fieldMetadata.nn)
        }
      }
      i += 1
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

    val sql = new StringBuilder(
      "SELECT c.oid, a.attnum, a.attname, c.relname, n.nspname, "
        + "a.attnotnull OR (t.typtype = 'd' AND t.typnotnull), "
    )

    if (connection.haveMinimumServerVersion(ServerVersion.v10)) {
      sql.append(
        "a.attidentity != '' OR pg_catalog.pg_get_expr(d.adbin, d.adrelid) LIKE '%nextval(%' "
      )
    } else {
      sql.append(
        "pg_catalog.pg_get_expr(d.adbin, d.adrelid) LIKE '%nextval(%' "
      )
    }
    sql.append(
      "FROM pg_catalog.pg_class c "
        + "JOIN pg_catalog.pg_namespace n ON (c.relnamespace = n.oid) "
        + "JOIN pg_catalog.pg_attribute a ON (c.oid = a.attrelid) "
        + "JOIN pg_catalog.pg_type t ON (a.atttypid = t.oid) "
        + "LEFT JOIN pg_catalog.pg_attrdef d ON (d.adrelid = a.attrelid AND d.adnum = a.attnum) "
        + "JOIN ("
    )

    var hasSourceInfo = false
    val oidSet = new HashSet[String]()
    var i = 0
    while (i < fields.length) {
      val field = fields(i)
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
      i += 1
    }
    sql.append(") vals ON (c.oid = vals.oid AND a.attnum = vals.attnum) ")

    if (!oidSet.isEmpty()) {
      sql.append("where c.oid in (")
      val it = oidSet.iterator()
      var first = true
      while (it.hasNext()) {
        if (!first) sql.append(",")
        sql.append(it.next())
        first = false
      }
      sql.append(")")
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
      val rrs = rs.nn
      while (rrs.next()) {
        val table = rrs.getLong(1).toInt
        val column = rrs.getLong(2).toInt
        val columnName = rrs.getString(3)
        val tableName = rrs.getString(4)
        val schemaName = rrs.getString(5)
        val nullable =
          if (rrs.getBoolean(6)) ResultSetMetaData.columnNoNulls
          else ResultSetMetaData.columnNullable
        val autoIncrement = rrs.getBoolean(7)
        val fieldMetadata =
          new FieldMetadata(
            columnName.nn,
            tableName.nn,
            schemaName.nn,
            nullable,
            autoIncrement
          )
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
    val metadata = field.getMetadata()
    if (metadata == null) "" else metadata.nn.schemaName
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
  override def getTableName(column: Int): String = getBaseTableName(column)

  @throws[SQLException]
  override def getBaseTableName(column: Int): String = {
    fetchFieldMetaData()
    val field = getField(column)
    val metadata = field.getMetadata()
    if (metadata == null) "" else metadata.nn.tableName
  }

  @throws[SQLException]
  override def getCatalogName(column: Int): String = ""

  @throws[SQLException]
  override def getColumnType(column: Int): Int = getSQLType(column)

  @throws[SQLException]
  override def getFormat(column: Int): Int = getField(column).getFormat()

  @throws[SQLException]
  override def getColumnTypeName(column: Int): String = {
    val tpe = getPGType(column)
    if (isAutoIncrement(column)) {
      if ("int4" == tpe) return "serial"
      else if ("int8" == tpe) return "bigserial"
      else if (
        "int2" == tpe && connection.haveMinimumServerVersion(ServerVersion.v9_2)
      ) return "smallserial"
    }
    if (tpe == null) "" else tpe.nn
  }

  @throws[SQLException]
  override def isReadOnly(column: Int): Boolean = false

  @throws[SQLException]
  override def isWritable(column: Int): Boolean = !isReadOnly(column)

  @throws[SQLException]
  override def isDefinitelyWritable(column: Int): Boolean = false

  // ********************************************************
  // END OF PUBLIC INTERFACE
  // ********************************************************

  @throws[SQLException]
  protected def getField(columnIndex: Int): Field = {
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
  protected def getPGType(columnIndex: Int): String | Null =
    connection.getTypeInfo().getPGType(getField(columnIndex).getOID())

  @throws[SQLException]
  protected def getSQLType(columnIndex: Int): Int =
    connection.getTypeInfo().getSQLType(getField(columnIndex).getOID())

  // ** JDBC 2 Extensions **

  @throws[SQLException]
  override def getColumnClassName(column: Int): String = {
    val field = getField(column)
    val result = connection.getTypeInfo().getJavaClass(field.getOID())

    if (result != null) {
      return result
    }

    val sqlType = getSQLType(column)
    if (sqlType == Types.ARRAY) {
      "java.sql.Array"
    } else {
      val tpe = getPGType(column)
      if ("unknown" == tpe) "java.lang.String"
      else "java.lang.Object"
    }
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean =
    iface.isAssignableFrom(getClass())

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this).asInstanceOf[T]
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }
}
