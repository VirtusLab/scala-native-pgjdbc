package javax.sql

/** Sent to a `RowSetListener` when a `RowSet` changes: its cursor moved, a row changed, or its whole contents did. */
class RowSetEvent(source: RowSet) extends java.util.EventObject(source)
