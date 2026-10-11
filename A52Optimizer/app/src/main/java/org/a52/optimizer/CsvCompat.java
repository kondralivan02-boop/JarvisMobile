package org.a52.optimizer;
import java.io.*;
import java.util.*;

/** Streaming export; never migrates or truncates the original logs. */
final class CsvCompat {
 static final String HEADER="time_ms,phase,available_bytes,total_bytes,threshold_bytes,low_memory,thermal_status,timer_lateness_ms,scenario,session,time_utc,elapsed_realtime_ms,own_process_trim_level,own_cpu_time_ms,own_java_heap_bytes";
 static final String[] COLUMNS=HEADER.split(",");
 static void convert(Reader source,Writer output)throws IOException{
  PushbackReader reader=new PushbackReader(source,1);
  List<String> row; String[] header=null;
  while((row=record(reader))!=null){
   if(row.size()==1&&row.get(0).isEmpty())continue;
   if(row.get(0).equals("time_ms")){header=row.toArray(new String[0]);continue;}
   String[] values=new String[15];Arrays.fill(values,"");
   if(header==null){
    if(row.size()!=8&&row.size()!=10&&row.size()!=13&&row.size()!=15)throw new IOException("Unknown legacy CSV width: "+row.size());
    for(int i=0;i<row.size();i++)values[i]=row.get(i);
   }else{
    if(row.size()!=header.length)throw new IOException("CSV header/row mismatch");
    for(int i=0;i<header.length;i++){
     int position=Arrays.asList(COLUMNS).indexOf(header[i]);
     if(position<0)throw new IOException("Unknown CSV column: "+header[i]);
     values[position]=row.get(i);
    }
   }
   if(values[10].isEmpty())try{values[10]=java.time.Instant.ofEpochMilli(Long.parseLong(values[0])).toString();}catch(RuntimeException ignored){}
   for(int i=0;i<15;i++){if(i>0)output.write(',');output.write(CsvCodec.cell(values[i]));}output.write('\n');
  }
 }
 private static List<String> record(PushbackReader reader)throws IOException{
  List<String> cells=new ArrayList<>();StringBuilder field=new StringBuilder();boolean quote=false,seen=false;
  int c;
  while((c=reader.read())!=-1){seen=true;
   if(c=='"'){
    if(quote){int n=reader.read();if(n=='"'){field.append('"');continue;}quote=false;if(n!=-1)reader.unread(n);}
    else if(field.length()==0)quote=true;else throw new IOException("Invalid quote");
   }else if(!quote&&(c==','||c=='\n')){cells.add(field.toString());field.setLength(0);if(c=='\n')return cells;}
   else if(c!='\r'||quote)field.append((char)c);
   if(field.length()>65536)throw new IOException("CSV field too large");
  }
  if(quote)throw new IOException("Unterminated CSV quote");
  if(!seen)return null;cells.add(field.toString());return cells;
 }
}
