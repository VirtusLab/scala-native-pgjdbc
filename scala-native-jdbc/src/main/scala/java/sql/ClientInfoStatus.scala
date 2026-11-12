package java.sql

enum ClientInfoStatus extends Enum[ClientInfoStatus] {
  case REASON_UNKNOWN, REASON_UNKNOWN_PROPERTY, REASON_VALUE_INVALID,
    REASON_VALUE_TRUNCATED
}
