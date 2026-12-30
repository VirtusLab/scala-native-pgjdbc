/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.util.{HashMap, Locale, Map}

/**
 * Provides constants for well-known backend OIDs for the types we commonly use.
 */
object Oid {
  final val UNSPECIFIED = 0
  final val INT2 = 21
  final val INT2_ARRAY = 1005
  final val INT4 = 23
  final val INT4_ARRAY = 1007
  final val INT8 = 20
  final val INT8_ARRAY = 1016
  final val TEXT = 25
  final val TEXT_ARRAY = 1009
  final val NUMERIC = 1700
  final val NUMERIC_ARRAY = 1231
  final val FLOAT4 = 700
  final val FLOAT4_ARRAY = 1021
  final val FLOAT8 = 701
  final val FLOAT8_ARRAY = 1022
  final val BOOL = 16
  final val BOOL_ARRAY = 1000
  final val DATE = 1082
  final val DATE_ARRAY = 1182
  final val TIME = 1083
  final val TIME_ARRAY = 1183
  final val TIMETZ = 1266
  final val TIMETZ_ARRAY = 1270
  final val TIMESTAMP = 1114
  final val TIMESTAMP_ARRAY = 1115
  final val TIMESTAMPTZ = 1184
  final val TIMESTAMPTZ_ARRAY = 1185
  final val BYTEA = 17
  final val BYTEA_ARRAY = 1001
  final val VARCHAR = 1043
  final val VARCHAR_ARRAY = 1015
  final val OID = 26
  final val OID_ARRAY = 1028
  final val BPCHAR = 1042
  final val BPCHAR_ARRAY = 1014
  final val MONEY = 790
  final val MONEY_ARRAY = 791
  final val NAME = 19
  final val NAME_ARRAY = 1003
  final val BIT = 1560
  final val BIT_ARRAY = 1561
  final val VOID = 2278
  final val INTERVAL = 1186
  final val INTERVAL_ARRAY = 1187
  final val CHAR = 18 // This is not char(N), this is "char" a single byte type.
  final val CHAR_ARRAY = 1002
  final val VARBIT = 1562
  final val VARBIT_ARRAY = 1563
  final val UUID = 2950
  final val UUID_ARRAY = 2951
  final val XML = 142
  final val XML_ARRAY = 143
  final val POINT = 600
  final val POINT_ARRAY = 1017
  final val BOX = 603
  final val BOX_ARRAY = 1020
  final val JSONB = 3802
  final val JSONB_ARRAY = 3807
  final val JSON = 114
  final val JSON_ARRAY = 199
  final val REF_CURSOR = 1790
  final val REF_CURSOR_ARRAY = 2201
  final val LINE = 628
  final val LSEG = 601
  final val PATH = 602
  final val POLYGON = 604
  final val CIRCLE = 718
  final val CIDR = 650
  final val INET = 869
  final val MACADDR = 829
  final val MACADDR8 = 774
  final val TSVECTOR = 3614
  final val TSQUERY = 3615

  // Scala Native: no reflection (Oid.class.getFields()/Field.getInt), so the public constants are
  // listed explicitly, in declaration order, with Field.getName() as the name.
  private val ALL_OIDS: Array[(String, Int)] = Array(
    "UNSPECIFIED" -> UNSPECIFIED,
    "INT2" -> INT2,
    "INT2_ARRAY" -> INT2_ARRAY,
    "INT4" -> INT4,
    "INT4_ARRAY" -> INT4_ARRAY,
    "INT8" -> INT8,
    "INT8_ARRAY" -> INT8_ARRAY,
    "TEXT" -> TEXT,
    "TEXT_ARRAY" -> TEXT_ARRAY,
    "NUMERIC" -> NUMERIC,
    "NUMERIC_ARRAY" -> NUMERIC_ARRAY,
    "FLOAT4" -> FLOAT4,
    "FLOAT4_ARRAY" -> FLOAT4_ARRAY,
    "FLOAT8" -> FLOAT8,
    "FLOAT8_ARRAY" -> FLOAT8_ARRAY,
    "BOOL" -> BOOL,
    "BOOL_ARRAY" -> BOOL_ARRAY,
    "DATE" -> DATE,
    "DATE_ARRAY" -> DATE_ARRAY,
    "TIME" -> TIME,
    "TIME_ARRAY" -> TIME_ARRAY,
    "TIMETZ" -> TIMETZ,
    "TIMETZ_ARRAY" -> TIMETZ_ARRAY,
    "TIMESTAMP" -> TIMESTAMP,
    "TIMESTAMP_ARRAY" -> TIMESTAMP_ARRAY,
    "TIMESTAMPTZ" -> TIMESTAMPTZ,
    "TIMESTAMPTZ_ARRAY" -> TIMESTAMPTZ_ARRAY,
    "BYTEA" -> BYTEA,
    "BYTEA_ARRAY" -> BYTEA_ARRAY,
    "VARCHAR" -> VARCHAR,
    "VARCHAR_ARRAY" -> VARCHAR_ARRAY,
    "OID" -> OID,
    "OID_ARRAY" -> OID_ARRAY,
    "BPCHAR" -> BPCHAR,
    "BPCHAR_ARRAY" -> BPCHAR_ARRAY,
    "MONEY" -> MONEY,
    "MONEY_ARRAY" -> MONEY_ARRAY,
    "NAME" -> NAME,
    "NAME_ARRAY" -> NAME_ARRAY,
    "BIT" -> BIT,
    "BIT_ARRAY" -> BIT_ARRAY,
    "VOID" -> VOID,
    "INTERVAL" -> INTERVAL,
    "INTERVAL_ARRAY" -> INTERVAL_ARRAY,
    "CHAR" -> CHAR,
    "CHAR_ARRAY" -> CHAR_ARRAY,
    "VARBIT" -> VARBIT,
    "VARBIT_ARRAY" -> VARBIT_ARRAY,
    "UUID" -> UUID,
    "UUID_ARRAY" -> UUID_ARRAY,
    "XML" -> XML,
    "XML_ARRAY" -> XML_ARRAY,
    "POINT" -> POINT,
    "POINT_ARRAY" -> POINT_ARRAY,
    "BOX" -> BOX,
    "BOX_ARRAY" -> BOX_ARRAY,
    "JSONB" -> JSONB,
    "JSONB_ARRAY" -> JSONB_ARRAY,
    "JSON" -> JSON,
    "JSON_ARRAY" -> JSON_ARRAY,
    "REF_CURSOR" -> REF_CURSOR,
    "REF_CURSOR_ARRAY" -> REF_CURSOR_ARRAY,
    "LINE" -> LINE,
    "LSEG" -> LSEG,
    "PATH" -> PATH,
    "POLYGON" -> POLYGON,
    "CIRCLE" -> CIRCLE,
    "CIDR" -> CIDR,
    "INET" -> INET,
    "MACADDR" -> MACADDR,
    "MACADDR8" -> MACADDR8,
    "TSVECTOR" -> TSVECTOR,
    "TSQUERY" -> TSQUERY
  )

  private val OID_TO_NAME: Map[Integer, String] = new HashMap[Integer, String](100)
  private val NAME_TO_OID: Map[String, Integer] = new HashMap[String, Integer](100)

  for ((fieldName, oid) <- ALL_OIDS) {
    val name = fieldName.toUpperCase(Locale.ROOT)
    OID_TO_NAME.put(oid, name)
    NAME_TO_OID.put(name, oid)
  }

  /**
   * Returns the name of the oid as string.
   *
   * @param oid The oid to convert to name.
   * @return The name of the oid or {@code "<unknown>"} if oid no constant for oid value has been
   *         defined.
   */
  def toString(oid: Int): String = {
    var name: String | Null = OID_TO_NAME.get(oid)
    if (name == null) {
      name = "<unknown:" + oid + ">"
    }
    name.asInstanceOf[String]
  }

  @throws[PSQLException]
  def valueOf(oid: String): Int = {
    if (oid.length() > 0 && !Character.isDigit(oid.charAt(0))) {
      var id: Integer | Null = NAME_TO_OID.get(oid)
      if (id == null) {
        id = NAME_TO_OID.get(oid.toUpperCase(Locale.ROOT))
      }
      if (id != null) {
        return id.asInstanceOf[Integer].intValue()
      }
    } else {
      try {
        // OID are unsigned 32bit integers, so Integer.parseInt is not enough
        return java.lang.Long.parseLong(oid).toInt
      } catch {
        case _: NumberFormatException =>
        // Throw exception below if parsing fails
      }
    }
    throw new PSQLException(
      GT.tr("oid type {0} not known and not a number", oid),
      PSQLState.INVALID_PARAMETER_VALUE
    )
  }
}
