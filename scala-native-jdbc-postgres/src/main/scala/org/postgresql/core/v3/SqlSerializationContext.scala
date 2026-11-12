/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core.v3

trait SqlSerializationContext {
  def getStandardConformingStrings(): Boolean
  def getIdempotent(): Boolean
}

object SqlSerializationContext {
  def of(
      standardConformingStrings: Boolean,
      idempotent: Boolean
  ): SqlSerializationContext = {
    if (standardConformingStrings) {
      if (idempotent) DefaultSqlSerializationContext.STDSTR_IDEMPOTENT
      else DefaultSqlSerializationContext.STDSTR_NONIDEMPOTENT
    } else {
      if (idempotent) DefaultSqlSerializationContext.NONSTDSTR_IDEMPOTENT
      else DefaultSqlSerializationContext.NONSTDSTR_NONIDEMPOTENT
    }
  }
}
