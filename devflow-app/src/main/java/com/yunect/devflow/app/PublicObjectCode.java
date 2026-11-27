package com.yunect.devflow.app;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** A missing public number must not be exported as a misleading identifier. */
final class PublicObjectCode {
 private PublicObjectCode() {}
 static String format(String prefix, Map<UUID,Long> numbers, UUID id) {
  Long value=numbers.get(id);
  if(value==null || value<1)throw new IllegalArgumentException("public number unavailable; retry export");
  return prefix+"-"+String.format(Locale.ROOT,"%05d",value);
 }
}
