package org.a52.optimizer;
final class CsvCodec {
 static String cell(String value){if(value==null)return "";
 if(value.contains(",")||value.contains("\"")||value.contains("\n")||value.contains("\r"))
 return "\""+value.replace("\"","\"\"")+"\""; return value;}
}
