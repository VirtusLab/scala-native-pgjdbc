/*
 * Copyright (c) 2005, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.core.{
  BaseConnection,
  BaseStatement,
  Oid,
  QueryExecutor,
  ServerVersion,
  TypeInfo
}
import org.postgresql.util.{GT, PGobject, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.sql.{PreparedStatement, ResultSet, SQLException, Types}
import java.util.concurrent.{ConcurrentHashMap, ConcurrentMap}
import java.util.logging.{Level, Logger}
import java.util.{
  Collections,
  HashMap => JHashMap,
  Iterator => JIterator,
  Locale,
  Map => JMap
}

import scala.util.boundary
import scala.util.boundary.break

object TypeInfoCache {
  private val LOGGER: Logger =
    Logger.getLogger(classOf[TypeInfoCache].getName())

  // basic pg types info:
  // 0 - type name
  // 1 - type oid
  // 2 - sql type
  // 3 - java class
  // 4 - array type oid
  private val types: Array[Array[AnyRef]] = Array(
    Array[AnyRef](
      "int2",
      Integer.valueOf(Oid.INT2),
      Integer.valueOf(Types.SMALLINT),
      "java.lang.Integer",
      Integer.valueOf(Oid.INT2_ARRAY)
    ),
    Array[AnyRef](
      "int4",
      Integer.valueOf(Oid.INT4),
      Integer.valueOf(Types.INTEGER),
      "java.lang.Integer",
      Integer.valueOf(Oid.INT4_ARRAY)
    ),
    Array[AnyRef](
      "oid",
      Integer.valueOf(Oid.OID),
      Integer.valueOf(Types.BIGINT),
      "java.lang.Long",
      Integer.valueOf(Oid.OID_ARRAY)
    ),
    Array[AnyRef](
      "int8",
      Integer.valueOf(Oid.INT8),
      Integer.valueOf(Types.BIGINT),
      "java.lang.Long",
      Integer.valueOf(Oid.INT8_ARRAY)
    ),
    Array[AnyRef](
      "money",
      Integer.valueOf(Oid.MONEY),
      Integer.valueOf(Types.DOUBLE),
      "java.lang.Double",
      Integer.valueOf(Oid.MONEY_ARRAY)
    ),
    Array[AnyRef](
      "numeric",
      Integer.valueOf(Oid.NUMERIC),
      Integer.valueOf(Types.NUMERIC),
      "java.math.BigDecimal",
      Integer.valueOf(Oid.NUMERIC_ARRAY)
    ),
    Array[AnyRef](
      "float4",
      Integer.valueOf(Oid.FLOAT4),
      Integer.valueOf(Types.REAL),
      "java.lang.Float",
      Integer.valueOf(Oid.FLOAT4_ARRAY)
    ),
    Array[AnyRef](
      "float8",
      Integer.valueOf(Oid.FLOAT8),
      Integer.valueOf(Types.DOUBLE),
      "java.lang.Double",
      Integer.valueOf(Oid.FLOAT8_ARRAY)
    ),
    Array[AnyRef](
      "char",
      Integer.valueOf(Oid.CHAR),
      Integer.valueOf(Types.CHAR),
      "java.lang.String",
      Integer.valueOf(Oid.CHAR_ARRAY)
    ),
    Array[AnyRef](
      "bpchar",
      Integer.valueOf(Oid.BPCHAR),
      Integer.valueOf(Types.CHAR),
      "java.lang.String",
      Integer.valueOf(Oid.BPCHAR_ARRAY)
    ),
    Array[AnyRef](
      "varchar",
      Integer.valueOf(Oid.VARCHAR),
      Integer.valueOf(Types.VARCHAR),
      "java.lang.String",
      Integer.valueOf(Oid.VARCHAR_ARRAY)
    ),
    Array[AnyRef](
      "varbit",
      Integer.valueOf(Oid.VARBIT),
      Integer.valueOf(Types.OTHER),
      "java.lang.String",
      Integer.valueOf(Oid.VARBIT_ARRAY)
    ),
    Array[AnyRef](
      "text",
      Integer.valueOf(Oid.TEXT),
      Integer.valueOf(Types.VARCHAR),
      "java.lang.String",
      Integer.valueOf(Oid.TEXT_ARRAY)
    ),
    Array[AnyRef](
      "name",
      Integer.valueOf(Oid.NAME),
      Integer.valueOf(Types.VARCHAR),
      "java.lang.String",
      Integer.valueOf(Oid.NAME_ARRAY)
    ),
    Array[AnyRef](
      "bytea",
      Integer.valueOf(Oid.BYTEA),
      Integer.valueOf(Types.BINARY),
      "[B",
      Integer.valueOf(Oid.BYTEA_ARRAY)
    ),
    Array[AnyRef](
      "bool",
      Integer.valueOf(Oid.BOOL),
      Integer.valueOf(Types.BIT),
      "java.lang.Boolean",
      Integer.valueOf(Oid.BOOL_ARRAY)
    ),
    Array[AnyRef](
      "bit",
      Integer.valueOf(Oid.BIT),
      Integer.valueOf(Types.BIT),
      "java.lang.Boolean",
      Integer.valueOf(Oid.BIT_ARRAY)
    ),
    Array[AnyRef](
      "date",
      Integer.valueOf(Oid.DATE),
      Integer.valueOf(Types.DATE),
      "java.sql.Date",
      Integer.valueOf(Oid.DATE_ARRAY)
    ),
    Array[AnyRef](
      "time",
      Integer.valueOf(Oid.TIME),
      Integer.valueOf(Types.TIME),
      "java.sql.Time",
      Integer.valueOf(Oid.TIME_ARRAY)
    ),
    Array[AnyRef](
      "timetz",
      Integer.valueOf(Oid.TIMETZ),
      Integer.valueOf(Types.TIME),
      "java.sql.Time",
      Integer.valueOf(Oid.TIMETZ_ARRAY)
    ),
    Array[AnyRef](
      "timestamp",
      Integer.valueOf(Oid.TIMESTAMP),
      Integer.valueOf(Types.TIMESTAMP),
      "java.sql.Timestamp",
      Integer.valueOf(Oid.TIMESTAMP_ARRAY)
    ),
    Array[AnyRef](
      "timestamptz",
      Integer.valueOf(Oid.TIMESTAMPTZ),
      Integer.valueOf(Types.TIMESTAMP),
      "java.sql.Timestamp",
      Integer.valueOf(Oid.TIMESTAMPTZ_ARRAY)
    ),
    Array[AnyRef](
      "refcursor",
      Integer.valueOf(Oid.REF_CURSOR),
      Integer.valueOf(Types.REF_CURSOR),
      "java.sql.ResultSet",
      Integer.valueOf(Oid.REF_CURSOR_ARRAY)
    ),
    Array[AnyRef](
      "json",
      Integer.valueOf(Oid.JSON),
      Integer.valueOf(Types.OTHER),
      "org.postgresql.util.PGobject",
      Integer.valueOf(Oid.JSON_ARRAY)
    ),
    Array[AnyRef](
      "point",
      Integer.valueOf(Oid.POINT),
      Integer.valueOf(Types.OTHER),
      "org.postgresql.geometric.PGpoint",
      Integer.valueOf(Oid.POINT_ARRAY)
    ),
    Array[AnyRef](
      "box",
      Integer.valueOf(Oid.BOX),
      Integer.valueOf(Types.OTHER),
      "org.postgresql.geometric.PGBox",
      Integer.valueOf(Oid.BOX_ARRAY)
    )
  )

  /** PG maps several alias to real type names. When we do queries against
    * pg_catalog, we must use the real type, not an alias, so use this mapping.
    *
    * <p> Additional values used at runtime (including case variants) will be
    * added to the map. </p>
    */
  private val TYPE_ALIASES: ConcurrentMap[String, String] =
    new ConcurrentHashMap[String, String](30)

  locally {
    TYPE_ALIASES.put("bool", "bool")
    TYPE_ALIASES.put("boolean", "bool")
    TYPE_ALIASES.put("smallint", "int2")
    TYPE_ALIASES.put("int2", "int2")
    TYPE_ALIASES.put("int", "int4")
    TYPE_ALIASES.put("integer", "int4")
    TYPE_ALIASES.put("int4", "int4")
    TYPE_ALIASES.put("long", "int8")
    TYPE_ALIASES.put("int8", "int8")
    TYPE_ALIASES.put("bigint", "int8")
    TYPE_ALIASES.put("float", "float8")
    TYPE_ALIASES.put("real", "float4")
    TYPE_ALIASES.put("float4", "float4")
    TYPE_ALIASES.put("double", "float8")
    TYPE_ALIASES.put("double precision", "float8")
    TYPE_ALIASES.put("float8", "float8")
    TYPE_ALIASES.put("decimal", "numeric")
    TYPE_ALIASES.put("numeric", "numeric")
    TYPE_ALIASES.put("character varying", "varchar")
    TYPE_ALIASES.put("varchar", "varchar")
    TYPE_ALIASES.put("time without time zone", "time")
    TYPE_ALIASES.put("time", "time")
    TYPE_ALIASES.put("time with time zone", "timetz")
    TYPE_ALIASES.put("timetz", "timetz")
    TYPE_ALIASES.put("timestamp without time zone", "timestamp")
    TYPE_ALIASES.put("timestamp", "timestamp")
    TYPE_ALIASES.put("timestamp with time zone", "timestamptz")
    TYPE_ALIASES.put("timestamptz", "timestamptz")
  }

  private def getSQLTypeQuery(typoidParam: Boolean): String = {
    // There's no great way of telling what's an array type.
    // People can name their own types starting with _.
    // Other types use typelem that aren't actually arrays, like box.
    //
    // in case of multiple records (in different schemas) choose the one from the current
    // schema,
    // otherwise take the last version of a type that is at least more deterministic then before
    // (keeping old behaviour of finding types, that should not be found without correct search
    // path)
    val sql = new java.lang.StringBuilder()
    sql.append(
      "SELECT typinput='pg_catalog.array_in'::regproc as is_array, typtype, typname, pg_type.oid "
    )
    sql.append("  FROM pg_catalog.pg_type ")
    sql.append("  LEFT JOIN (select ns.oid as nspoid, ns.nspname, r.r ")
    sql.append("          from pg_namespace as ns ")
    // -- go with older way of unnesting array to be compatible with 8.0
    sql.append(
      "          join ( select s.r, (current_schemas(false))[s.r] as nspname "
    )
    sql.append(
      "                   from generate_series(1, array_upper(current_schemas(false), 1)) as s(r) ) as r "
    )
    sql.append("         using ( nspname ) ")
    sql.append("       ) as sp ")
    sql.append("    ON sp.nspoid = typnamespace ")
    if (typoidParam) {
      sql.append(" WHERE pg_type.oid = ? ")
    }
    sql.append(" ORDER BY sp.r, pg_type.oid DESC;")
    sql.toString()
  }

  @throws[SQLException]
  private def getSQLTypeFromQueryResult(rs: ResultSet): Int = {
    var `type`: Integer | Null = null
    val isArray = rs.getBoolean("is_array")
    val typtype = rs.getString("typtype")
    if (isArray) {
      `type` = Integer.valueOf(Types.ARRAY)
    } else if ("c".equals(typtype)) {
      `type` = Integer.valueOf(Types.STRUCT)
    } else if ("d".equals(typtype)) {
      `type` = Integer.valueOf(Types.DISTINCT)
    } else if ("e".equals(typtype)) {
      `type` = Integer.valueOf(Types.VARCHAR)
    }
    if (`type` == null) {
      `type` = Integer.valueOf(Types.OTHER)
    }
    `type`.asInstanceOf[Integer].intValue()
  }
}

class TypeInfoCache(conn: BaseConnection, unknownLength: Int) extends TypeInfo {
  import TypeInfoCache._

  // pgname (String) -> java.sql.Types (Integer)
  // needs to be synchronized because the iterator is returned
  // from getPGTypeNamesWithSQLTypes()
  private val pgNameToSQLType: JMap[String, Integer] =
    Collections.synchronizedMap(
      new JHashMap[String, Integer](Math.round(types.length * 1.5).toInt)
    )

  private val oidToSQLType: JMap[Integer, Integer] =
    Collections.synchronizedMap(
      new JHashMap[Integer, Integer](Math.round(types.length * 1.5).toInt)
    )

  // pgname (String) -> java class name (String)
  // ie "text" -> "java.lang.String"
  private val pgNameToJavaClass: JMap[String, String] =
    new JHashMap[String, String](Math.round(types.length * 1.5).toInt)

  // oid (Integer) -> pgname (String)
  private val oidToPgName: JMap[Integer, String] =
    new JHashMap[Integer, String](Math.round(types.length * 1.5).toInt)
  // pgname (String) -> oid (Integer)
  private val pgNameToOid: JMap[String, Integer] =
    new JHashMap[String, Integer](Math.round(types.length * 1.5).toInt)

  private val javaArrayTypeToOid: JMap[String, Integer] =
    new JHashMap[String, Integer](Math.round(types.length * 1.5).toInt)

  // pgname (String) -> extension pgobject (Class)
  private val pgNameToPgObject: JMap[String, Class[? <: PGobject]] =
    new JHashMap[String, Class[? <: PGobject]](
      Math.round(types.length * 1.5).toInt
    )

  // type array oid -> base type's oid
  private val pgArrayToPgType: JMap[Integer, Integer] =
    new JHashMap[Integer, Integer](Math.round(types.length * 1.5).toInt)

  // array type oid -> base type array element delimiter
  private val arrayOidToDelimiter: JMap[Integer, Character] =
    new JHashMap[Integer, Character](Math.round(types.length * 2.5).toInt)

  private var getOidStatementSimple: PreparedStatement | Null = null
  private var getOidStatementComplexNonArray: PreparedStatement | Null = null
  private var getOidStatementComplexArray: PreparedStatement | Null = null
  private var getNameStatement: PreparedStatement | Null = null
  private var getArrayElementOidStatement: PreparedStatement | Null = null
  private var getArrayDelimiterStatement: PreparedStatement | Null = null
  private var getTypeInfoStatement: PreparedStatement | Null = null
  private var getAllTypeInfoStatement: PreparedStatement | Null = null

  private val lock = new ResourceLock()

  locally {
    val it = types.iterator
    while (it.hasNext) {
      val `type` = it.next()
      val pgTypeName = `type`(0).asInstanceOf[String]
      val oid = `type`(1).asInstanceOf[Integer]
      val sqlType = `type`(2).asInstanceOf[Integer]
      val javaClass = `type`(3).asInstanceOf[String]
      val arrayOid = `type`(4).asInstanceOf[Integer]
      addCoreType(pgTypeName, oid, sqlType, javaClass, arrayOid)
    }
    pgNameToJavaClass.put("hstore", classOf[JMap[?, ?]].getName())
  }

  override def addCoreType(
      pgTypeName: String,
      oid: Integer,
      sqlType: Integer,
      javaClass: String,
      arrayOid: Integer
  ): Unit = {
    val ignore = lock.obtain()
    try {
      pgNameToJavaClass.put(pgTypeName, javaClass)
      pgNameToOid.put(pgTypeName, oid)
      oidToPgName.put(oid, pgTypeName)
      javaArrayTypeToOid.put(javaClass, arrayOid)
      pgArrayToPgType.put(arrayOid, oid)
      pgNameToSQLType.put(pgTypeName, sqlType)
      oidToSQLType.put(oid, sqlType)

      // Currently we hardcode all core types array delimiter
      // to a comma. In a stock install the only exception is
      // the box datatype and it's not a JDBC core type.
      //
      var delim: Character = Character.valueOf(',')
      if ("box".equals(pgTypeName)) delim = Character.valueOf(';')
      arrayOidToDelimiter.put(oid, delim)
      arrayOidToDelimiter.put(arrayOid, delim)

      var pgArrayTypeName = pgTypeName + "[]"
      pgNameToJavaClass.put(pgArrayTypeName, "java.sql.Array")
      pgNameToSQLType.put(pgArrayTypeName, Integer.valueOf(Types.ARRAY))
      oidToSQLType.put(arrayOid, Integer.valueOf(Types.ARRAY))
      pgNameToOid.put(pgArrayTypeName, arrayOid)
      pgArrayTypeName = "_" + pgTypeName
      if (!pgNameToJavaClass.containsKey(pgArrayTypeName)) {
        pgNameToJavaClass.put(pgArrayTypeName, "java.sql.Array")
        pgNameToSQLType.put(pgArrayTypeName, Integer.valueOf(Types.ARRAY))
        pgNameToOid.put(pgArrayTypeName, arrayOid)
        oidToPgName.put(arrayOid, pgArrayTypeName)
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  override def addDataType(
      `type`: String,
      klass: Class[_ <: PGobject]
  ): Unit = {
    val ignore = lock.obtain()
    try {
      pgNameToPgObject.put(`type`, klass)
      pgNameToJavaClass.put(`type`, klass.getName())
    } finally ignore.close()
  }

  override def getPGTypeNamesWithSQLTypes(): JIterator[String] =
    pgNameToSQLType.keySet().iterator()

  override def getPGTypeOidsWithSQLTypes(): JIterator[Integer] =
    oidToSQLType.keySet().iterator()

  @throws[SQLException]
  private def prepareGetAllTypeInfoStatement(): PreparedStatement = {
    var s = this.getAllTypeInfoStatement
    if (s == null) {
      s = conn.prepareStatement(getSQLTypeQuery(false))
      this.getAllTypeInfoStatement = s
    }
    s.asInstanceOf[PreparedStatement]
  }

  @throws[SQLException]
  def cacheSQLTypes(): Unit = {
    LOGGER.log(Level.FINEST, "caching all SQL typecodes")
    val stmt = prepareGetAllTypeInfoStatement()
    // Go through BaseStatement to avoid transaction start.
    if (
      !stmt
        .asInstanceOf[BaseStatement]
        .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
    ) {
      throw new PSQLException(
        GT.tr("No results were returned by the query."),
        PSQLState.NO_DATA
      )
    }
    val rs = castNonNull(stmt.getResultSet())
    while (rs.next()) {
      val typeName = castNonNull(rs.getString("typname"))
      val t = Integer.valueOf(getSQLTypeFromQueryResult(rs))
      if (!pgNameToSQLType.containsKey(typeName)) {
        pgNameToSQLType.put(typeName, t)
      }

      val typeOid =
        Integer.valueOf(longOidToInt(castNonNull(rs.getLong("oid"))))
      if (!oidToSQLType.containsKey(typeOid)) {
        oidToSQLType.put(typeOid, t)
      }
    }
    rs.close()
  }

  @throws[SQLException]
  private def prepareGetTypeInfoStatement(): PreparedStatement = {
    var s = this.getTypeInfoStatement
    if (s == null) {
      s = conn.prepareStatement(getSQLTypeQuery(true))
      this.getTypeInfoStatement = s
    }
    s.asInstanceOf[PreparedStatement]
  }

  @throws[SQLException]
  override def getSQLType(pgTypeName: String): Int = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        /*
          Get a few things out of the way such as arrays and known types
         */
        if (pgTypeName.endsWith("[]")) {
          break(Types.ARRAY)
        }
        var i: Integer | Null = this.pgNameToSQLType.get(pgTypeName)
        if (i != null) {
          break(i.intValue())
        }

        /*
          All else fails then we will query the database.
          save for future calls
         */
        i = Integer.valueOf(getSQLType(castNonNull(getPGType(pgTypeName))))

        pgNameToSQLType.put(pgTypeName, i)
        i.intValue()
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  override def getJavaArrayType(className: String): Int = {
    val ignore = lock.obtain()
    try {
      val oid = javaArrayTypeToOid.get(className)
      if (oid == null) Oid.UNSPECIFIED else oid.intValue()
    } finally ignore.close()
  }

  @throws[SQLException]
  override def getSQLType(typeOid: Int): Int = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        if (typeOid == Oid.UNSPECIFIED) {
          break(Types.OTHER)
        }

        val boxed = Integer.valueOf(typeOid)
        val i = oidToSQLType.get(boxed)
        if (i != null) {
          break(i.intValue())
        }

        LOGGER.log(
          Level.FINEST,
          "querying SQL typecode for pg type oid ''{0}''",
          java.lang.Long.valueOf(intOidToLong(typeOid))
        )

        val stmt = prepareGetTypeInfoStatement()
        stmt.setLong(1, intOidToLong(typeOid))

        // Go through BaseStatement to avoid transaction start.
        if (
          !stmt
            .asInstanceOf[BaseStatement]
            .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
        ) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }
        val rs = castNonNull(stmt.getResultSet())
        var sqlType = Types.OTHER
        if (rs.next()) sqlType = getSQLTypeFromQueryResult(rs)
        rs.close()

        oidToSQLType.put(boxed, Integer.valueOf(sqlType))
        sqlType
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  private def getOidStatement(pgTypeName: String): PreparedStatement =
    boundary {
      val isArray = pgTypeName.endsWith("[]")
      val hasQuote = pgTypeName.contains("\"")
      val dotIndex = pgTypeName.indexOf('.')

      if (dotIndex == -1 && !hasQuote && !isArray) {
        var simple = this.getOidStatementSimple
        if (simple == null) {
          // see comments in @getSQLType()
          // -- go with older way of unnesting array to be compatible with 8.0
          val sql =
            "SELECT pg_type.oid, typname " +
              "  FROM pg_catalog.pg_type " +
              "  LEFT " +
              "  JOIN (select ns.oid as nspoid, ns.nspname, r.r " +
              "          from pg_namespace as ns " +
              "          join ( select s.r, (current_schemas(false))[s.r] as nspname " +
              "                   from generate_series(1, array_upper(current_schemas(false), 1)) as s(r) ) as r " +
              "         using ( nspname ) " +
              "       ) as sp " +
              "    ON sp.nspoid = typnamespace " +
              " WHERE typname = ? " +
              " ORDER BY sp.r, pg_type.oid DESC LIMIT 1;"
          simple = conn.prepareStatement(sql)
          this.getOidStatementSimple = simple
        }
        // coerce to lower case to handle upper case type names
        val lcName = pgTypeName.toLowerCase(Locale.ROOT)
        // default arrays are represented with _ as prefix ... this dont even work for public schema
        // fully
        val getOidStatementSimple = simple.asInstanceOf[PreparedStatement]
        getOidStatementSimple.setString(1, lcName)
        break(getOidStatementSimple)
      }

      val oidStatementComplex: PreparedStatement = if (isArray) {
        var complex = this.getOidStatementComplexArray
        if (complex == null) {
          val sql =
            if (conn.haveMinimumServerVersion(ServerVersion.v8_3))
              "SELECT t.typarray, arr.typname " +
                "  FROM pg_catalog.pg_type t" +
                "  JOIN pg_catalog.pg_namespace n ON t.typnamespace = n.oid" +
                "  JOIN pg_catalog.pg_type arr ON arr.oid = t.typarray" +
                " WHERE t.typname = ? AND (n.nspname = ? OR ? AND n.nspname = ANY (current_schemas(true)))" +
                " ORDER BY t.oid DESC LIMIT 1"
            else
              "SELECT t.oid, t.typname " +
                "  FROM pg_catalog.pg_type t" +
                "  JOIN pg_catalog.pg_namespace n ON t.typnamespace = n.oid" +
                " WHERE t.typelem = (SELECT oid FROM pg_catalog.pg_type WHERE typname = ?)" +
                " AND substring(t.typname, 1, 1) = '_' AND t.typlen = -1" +
                " AND (n.nspname = ? OR ? AND n.nspname = ANY (current_schemas(true)))" +
                " ORDER BY t.typelem DESC LIMIT 1"
          complex = conn.prepareStatement(sql)
          this.getOidStatementComplexArray = complex
        }
        complex.asInstanceOf[PreparedStatement]
      } else {
        var complex = this.getOidStatementComplexNonArray
        if (complex == null) {
          val sql =
            "SELECT t.oid, t.typname " +
              "  FROM pg_catalog.pg_type t" +
              "  JOIN pg_catalog.pg_namespace n ON t.typnamespace = n.oid" +
              " WHERE t.typname = ? AND (n.nspname = ? OR ? AND n.nspname = ANY (current_schemas(true)))" +
              " ORDER BY t.oid DESC LIMIT 1"
          complex = conn.prepareStatement(sql)
          this.getOidStatementComplexNonArray = complex
        }
        complex.asInstanceOf[PreparedStatement]
      }
      // type name requested may be schema specific, of the form "{schema}"."typeName",
      // or may check across all schemas where a schema is not specified.
      val fullName =
        if (isArray) pgTypeName.substring(0, pgTypeName.length() - 2)
        else pgTypeName
      var schema: String | Null = null
      var name: String = ""
      // simple use case
      if (dotIndex == -1) {
        schema = null
        name = fullName
      } else {
        if (fullName.startsWith("\"")) {
          if (fullName.endsWith("\"")) {
            val parts = fullName.split("\"\\.\"")
            schema = if (parts.length == 2) parts(0) + "\"" else null
            name = if (parts.length == 2) "\"" + parts(1) else parts(0)
          } else {
            val lastDotIndex = fullName.lastIndexOf('.')
            name = fullName.substring(lastDotIndex + 1)
            schema = fullName.substring(0, lastDotIndex)
          }
        } else {
          schema = fullName.substring(0, dotIndex)
          name = fullName.substring(dotIndex + 1)
        }
      }
      if (schema != null && schema.startsWith("\"") && schema.endsWith("\"")) {
        schema = schema.substring(1, schema.length() - 1)
      } else if (schema != null) {
        schema = schema.toLowerCase(Locale.ROOT)
      }
      if (name.startsWith("\"") && name.endsWith("\"")) {
        name = name.substring(1, name.length() - 1)
      } else {
        name = name.toLowerCase(Locale.ROOT)
      }
      oidStatementComplex.setString(1, name)
      oidStatementComplex.setString(2, schema)
      oidStatementComplex.setBoolean(3, schema == null)
      oidStatementComplex
    }

  @throws[SQLException]
  override def getPGType(pgTypeName: String): Int = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        // there really isn't anything else to return other than UNSPECIFIED here.
        if (pgTypeName == null) {
          break(Oid.UNSPECIFIED)
        }

        val cached = pgNameToOid.get(pgTypeName)
        if (cached != null) {
          break(cached.intValue())
        }

        val oidStatement = getOidStatement(pgTypeName)

        // Go through BaseStatement to avoid transaction start.
        if (
          !oidStatement
            .asInstanceOf[BaseStatement]
            .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
        ) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        var oid: Int = Oid.UNSPECIFIED
        val rs = castNonNull(oidStatement.getResultSet())
        if (rs.next()) {
          oid = rs.getLong(1).toInt
          val internalName = castNonNull(rs.getString(2))
          oidToPgName.put(Integer.valueOf(oid), internalName)
          pgNameToOid.put(internalName, Integer.valueOf(oid))
        }
        pgNameToOid.put(pgTypeName, Integer.valueOf(oid))
        rs.close()

        oid
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  override def getPGType(oid: Int): String | Null = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        if (oid == Oid.UNSPECIFIED) {
          // TODO: it would be great to forbid UNSPECIFIED argument, and make the return type non-nullable
          break(null)
        }

        val boxed = Integer.valueOf(oid)
        var pgTypeName: String | Null = oidToPgName.get(boxed)
        if (pgTypeName != null) {
          break(pgTypeName)
        }

        val stmt = prepareGetNameStatement()
        stmt.setInt(1, oid)

        // Go through BaseStatement to avoid transaction start.
        if (
          !stmt
            .asInstanceOf[BaseStatement]
            .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
        ) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        val rs = castNonNull(stmt.getResultSet())
        if (rs.next()) {
          val onPath = rs.getBoolean(1)
          val schema = castNonNull(rs.getString(2), "schema")
          val name = castNonNull(rs.getString(3), "name")
          if (onPath) {
            pgTypeName = name
            pgNameToOid.put(schema + "." + name, boxed)
          } else {
            // TODO: escaping !?
            pgTypeName = "\"" + schema + "\".\"" + name + "\""
            // if all is lowercase add special type info
            // TODO: should probably check for all special chars
            if (
              schema.equals(schema.toLowerCase(Locale.ROOT)) && schema.indexOf(
                '.'
              ) == -1
              && name
                .equals(name.toLowerCase(Locale.ROOT)) && name.indexOf('.') == -1
            ) {
              pgNameToOid.put(schema + "." + name, boxed)
            }
          }
          pgNameToOid.put(pgTypeName.asInstanceOf[String], boxed)
          oidToPgName.put(boxed, pgTypeName.asInstanceOf[String])
        }
        rs.close()

        pgTypeName
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  private def prepareGetNameStatement(): PreparedStatement = {
    var s = this.getNameStatement
    if (s == null) {
      val sql =
        "SELECT n.nspname = ANY(current_schemas(true)), n.nspname, t.typname " +
          "FROM pg_catalog.pg_type t " +
          "JOIN pg_catalog.pg_namespace n ON t.typnamespace = n.oid WHERE t.oid = ?"
      s = conn.prepareStatement(sql)
      this.getNameStatement = s
    }
    s.asInstanceOf[PreparedStatement]
  }

  @throws[SQLException]
  override def getPGArrayType(elementTypeName: String | Null): Int = {
    val resolvedElementTypeName = getTypeForAlias(elementTypeName)
    getPGType(resolvedElementTypeName + "[]")
  }

  /** Return the oid of the array's base element if it's an array, if not return
    * the provided oid. This doesn't do any database lookups, so it's only
    * useful for the originally provided type mappings. This is fine for it's
    * intended uses where we only have intimate knowledge of types that are
    * already known to the driver.
    *
    * @param oid
    *   input oid
    * @return
    *   oid of the array's base element or the provided oid (if not array)
    */
  protected def convertArrayToBaseOid(oid: Int): Int = {
    val ignore = lock.obtain()
    try {
      val i = pgArrayToPgType.get(Integer.valueOf(oid))
      if (i == null) oid else i.intValue()
    } finally ignore.close()
  }

  @throws[SQLException]
  override def getArrayDelimiter(oid: Int): Char = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        if (oid == Oid.UNSPECIFIED) {
          break(',')
        }

        val boxed = Integer.valueOf(oid)
        val cached = arrayOidToDelimiter.get(boxed)
        if (cached != null) {
          break(cached.charValue())
        }

        val stmt = prepareGetArrayDelimiterStatement()
        stmt.setInt(1, oid)

        // Go through BaseStatement to avoid transaction start.
        if (
          !stmt
            .asInstanceOf[BaseStatement]
            .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
        ) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        val rs = castNonNull(stmt.getResultSet())
        if (!rs.next()) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        val s = castNonNull(rs.getString(1))
        val delim = Character.valueOf(s.charAt(0))
        arrayOidToDelimiter.put(boxed, delim)

        rs.close()

        delim.charValue()
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  private def prepareGetArrayDelimiterStatement(): PreparedStatement = {
    var s = this.getArrayDelimiterStatement
    if (s == null) {
      val sql =
        "SELECT e.typdelim FROM pg_catalog.pg_type t, pg_catalog.pg_type e " +
          "WHERE t.oid = ? and t.typelem = e.oid"
      s = conn.prepareStatement(sql)
      this.getArrayDelimiterStatement = s
    }
    s.asInstanceOf[PreparedStatement]
  }

  @throws[SQLException]
  override def getPGArrayElement(oid: Int): Int = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        if (oid == Oid.UNSPECIFIED) {
          break(Oid.UNSPECIFIED)
        }

        val boxed = Integer.valueOf(oid)
        val cached = pgArrayToPgType.get(boxed)

        if (cached != null) {
          break(cached.intValue())
        }

        val stmt = prepareGetArrayElementOidStatement()
        stmt.setInt(1, oid)

        // Go through BaseStatement to avoid transaction start.
        if (
          !stmt
            .asInstanceOf[BaseStatement]
            .executeWithFlags(QueryExecutor.QUERY_SUPPRESS_BEGIN)
        ) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        val rs = castNonNull(stmt.getResultSet())
        if (!rs.next()) {
          throw new PSQLException(
            GT.tr("No results were returned by the query."),
            PSQLState.NO_DATA
          )
        }

        val pgType = Integer.valueOf(rs.getLong(1).toInt)
        val onPath = rs.getBoolean(2)
        val schema = rs.getString(3)
        val name = castNonNull(rs.getString(4))
        pgArrayToPgType.put(boxed, pgType)
        pgNameToOid.put(schema + "." + name, pgType)
        val fullName = "\"" + schema + "\".\"" + name + "\""
        pgNameToOid.put(fullName, pgType)
        if (onPath && name.equals(name.toLowerCase(Locale.ROOT))) {
          oidToPgName.put(pgType, name)
          pgNameToOid.put(name, pgType)
        } else {
          oidToPgName.put(pgType, fullName)
        }

        rs.close()

        pgType.intValue()
      }
    } finally ignore.close()
  }

  @throws[SQLException]
  private def prepareGetArrayElementOidStatement(): PreparedStatement = {
    var s = this.getArrayElementOidStatement
    if (s == null) {
      val sql =
        "SELECT e.oid, n.nspname = ANY(current_schemas(true)), n.nspname, e.typname " +
          "FROM pg_catalog.pg_type t JOIN pg_catalog.pg_type e ON t.typelem = e.oid " +
          "JOIN pg_catalog.pg_namespace n ON t.typnamespace = n.oid WHERE t.oid = ?"
      s = conn.prepareStatement(sql)
      this.getArrayElementOidStatement = s
    }
    s.asInstanceOf[PreparedStatement]
  }

  override def getPGobject(`type`: String): Class[? <: PGobject] | Null = {
    val ignore = lock.obtain()
    try {
      pgNameToPgObject.get(`type`)
    } finally ignore.close()
  }

  @throws[SQLException]
  override def getJavaClass(oid: Int): String = {
    val ignore = lock.obtain()
    try {
      // Scala Native: the boundary sits inside the try. With the try inside the boundary (Java's early returns
      // in try-with-resources), every break threw boundary.Break, and on Native a throw runs the system
      // unwinder; cache hits paid it on every call (docs/benchmark-results/2026-11-21-cpu.md).
      boundary {
        val pgTypeName = getPGType(oid)
        if (pgTypeName == null) {
          // Technically speaking, we should not be here
          // null result probably means oid == UNSPECIFIED which has no clear way
          // to map to Java
          break("java.lang.String")
        }

        var result: String | Null = pgNameToJavaClass.get(pgTypeName)
        if (result != null) {
          break(result)
        }

        if (getSQLType(pgTypeName) == Types.ARRAY) {
          result = "java.sql.Array"
          pgNameToJavaClass.put(pgTypeName, result)
        }

        if (result == null) "java.lang.String" else result.asInstanceOf[String]
      }
    } finally ignore.close()
  }

  override def getTypeForAlias(alias: String | Null): String | Null = boundary {
    if (alias == null) {
      break(null)
    }
    var `type`: String | Null = TYPE_ALIASES.get(alias)
    if (`type` != null) {
      break(`type`)
    }
    `type` = TYPE_ALIASES.get(alias.toLowerCase(Locale.ROOT))
    if (`type` == null) {
      `type` = alias
    }
    // populate for future use
    TYPE_ALIASES.put(alias, `type`.asInstanceOf[String])
    `type`
  }

  override def getPrecision(oid: Int, typmod: Int): Int = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.INT2           => 5
      case Oid.OID | Oid.INT4 => 10
      case Oid.INT8           => 19
      case Oid.FLOAT4         =>
        // For float4 and float8, we can normally only get 6 and 15
        // significant digits out, but extra_float_digits may raise
        // that number by up to two digits.
        8
      case Oid.FLOAT8  => 17
      case Oid.NUMERIC =>
        if (typmod == -1) 0
        else ((typmod - 4) & 0xffff0000) >> 16
      case Oid.CHAR | Oid.BOOL      => 1
      case Oid.BPCHAR | Oid.VARCHAR =>
        if (typmod == -1) unknownLength else typmod - 4
      // datetime types get the
      // "length in characters of the String representation"
      case Oid.DATE | Oid.TIME | Oid.TIMETZ | Oid.INTERVAL | Oid.TIMESTAMP |
          Oid.TIMESTAMPTZ =>
        getDisplaySize(baseOid, typmod)
      case Oid.BIT    => typmod
      case Oid.VARBIT =>
        if (typmod == -1) unknownLength else typmod
      case Oid.TEXT | Oid.BYTEA => unknownLength
      case _                    => unknownLength
    }
  }

  override def getScale(oid: Int, typmod: Int): Int = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.FLOAT4  => 8
      case Oid.FLOAT8  => 17
      case Oid.NUMERIC =>
        if (typmod == -1) 0
        else (typmod - 4) & 0xffff
      case Oid.TIME | Oid.TIMETZ | Oid.TIMESTAMP | Oid.TIMESTAMPTZ =>
        if (typmod == -1) 6 else typmod
      case Oid.INTERVAL =>
        if (typmod == -1) 6
        else typmod & 0xffff
      case _ => 0
    }
  }

  override def isCaseSensitive(oid: Int): Boolean = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.OID | Oid.INT2 | Oid.INT4 | Oid.INT8 | Oid.FLOAT4 | Oid.FLOAT8 |
          Oid.NUMERIC | Oid.BOOL | Oid.BIT | Oid.VARBIT | Oid.DATE | Oid.TIME |
          Oid.TIMETZ | Oid.TIMESTAMP | Oid.TIMESTAMPTZ | Oid.INTERVAL =>
        false
      case _ => true
    }
  }

  override def isSigned(oid: Int): Boolean = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.INT2 | Oid.INT4 | Oid.INT8 | Oid.FLOAT4 | Oid.FLOAT8 |
          Oid.NUMERIC =>
        true
      case _ => false
    }
  }

  override def getDisplaySize(oid: Int, typmod: Int): Int = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.INT2   => 6 // -32768 to +32767
      case Oid.INT4   => 11 // -2147483648 to +2147483647
      case Oid.OID    => 10 // 0 to 4294967295
      case Oid.INT8   => 20 // -9223372036854775808 to +9223372036854775807
      case Oid.FLOAT4 =>
        // varies based upon the extra_float_digits GUC.
        // These values are for the longest possible length.
        15 // sign + 9 digits + decimal point + e + sign + 2 digits
      case Oid.FLOAT8 =>
        25 // sign + 18 digits + decimal point + e + sign + 3 digits
      case Oid.CHAR => 1
      case Oid.BOOL => 1
      case Oid.DATE => 13 // "4713-01-01 BC" to "01/01/4713 BC" - "31/12/32767"
      case Oid.TIME | Oid.TIMETZ | Oid.TIMESTAMP | Oid.TIMESTAMPTZ =>
        // Calculate the number of decimal digits + the decimal point.
        val secondSize = typmod match {
          case -1 => 6 + 1
          case 0  => 0
          case 1  =>
            // Bizarrely SELECT '0:0:0.1'::time(1); returns 2 digits.
            2 + 1
          case _ => typmod + 1
        }

        // We assume the worst case scenario for all of these.
        // time = '00:00:00' = 8
        // date = '5874897-12-31' = 13 (although at large values second precision is lost)
        // date = '294276-11-20' = 12 --enable-integer-datetimes
        // zone = '+11:30' = 6;

        baseOid match {
          case Oid.TIME        => 8 + secondSize
          case Oid.TIMETZ      => 8 + secondSize + 6
          case Oid.TIMESTAMP   => 13 + 1 + 8 + secondSize
          case Oid.TIMESTAMPTZ => 13 + 1 + 8 + secondSize + 6
          case _               =>
            throw new IllegalStateException(
              "oid " + baseOid + " should not appear here"
            )
        }
      case Oid.INTERVAL =>
        // SELECT LENGTH('-123456789 years 11 months 33 days 23 hours 10.123456 seconds'::interval);
        49
      case Oid.VARCHAR | Oid.BPCHAR =>
        if (typmod == -1) unknownLength else typmod - 4
      case Oid.NUMERIC =>
        if (typmod == -1)
          131089 // SELECT LENGTH(pow(10::numeric,131071)); 131071 = 2^17-1
        else {
          val precision = (typmod - 4 >> 16) & 0xffff
          val scale = (typmod - 4) & 0xffff
          // sign + digits + decimal point (only if we have nonzero scale)
          1 + precision + (if (scale != 0) 1 else 0)
        }
      case Oid.BIT    => typmod
      case Oid.VARBIT =>
        if (typmod == -1) unknownLength else typmod
      case Oid.TEXT | Oid.BYTEA => unknownLength
      case _                    => unknownLength
    }
  }

  override def getMaximumPrecision(oid: Int): Int = {
    val baseOid = convertArrayToBaseOid(oid)
    baseOid match {
      case Oid.NUMERIC           => 1000
      case Oid.TIME | Oid.TIMETZ =>
        // Technically this depends on the --enable-integer-datetimes
        // configure setting. It is 6 with integer and 10 with float.
        6
      case Oid.TIMESTAMP | Oid.TIMESTAMPTZ | Oid.INTERVAL => 6
      case Oid.BPCHAR | Oid.VARCHAR                       => 10485760
      case Oid.BIT | Oid.VARBIT                           => 83886080
      case _                                              => 0
    }
  }

  @throws[SQLException]
  override def requiresQuoting(oid: Int): Boolean = {
    val sqlType = getSQLType(oid)
    requiresQuotingSqlType(sqlType)
  }

  /** Returns true if particular sqlType requires quoting. This method is used
    * internally by the driver, so it might disappear without notice.
    *
    * @param sqlType
    *   sql type as in java.sql.Types
    * @return
    *   true if the type requires quoting
    * @throws SQLException
    *   if something goes wrong
    */
  @throws[SQLException]
  override def requiresQuotingSqlType(sqlType: Int): Boolean = {
    sqlType match {
      case Types.BIGINT | Types.DOUBLE | Types.FLOAT | Types.INTEGER |
          Types.REAL | Types.SMALLINT | Types.TINYINT | Types.NUMERIC |
          Types.DECIMAL =>
        false
      case _ => true
    }
  }

  @throws[SQLException]
  override def longOidToInt(oid: Long): Int = {
    if ((oid & 0xffffffff00000000L) != 0) {
      throw new PSQLException(
        GT.tr(
          "Value is not an OID: {0}",
          java.lang.Long.valueOf(oid)
        ),
        PSQLState.NUMERIC_VALUE_OUT_OF_RANGE
      )
    }
    oid.toInt
  }

  override def intOidToLong(oid: Int): Long =
    (oid.toLong) & 0xffffffffL
}
