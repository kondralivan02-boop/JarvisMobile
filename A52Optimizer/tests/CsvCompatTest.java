package org.a52.optimizer;
import java.io.*;
public class CsvCompatTest {
 static int count;
 static void check(boolean ok){if(!ok)throw new AssertionError("case "+count);count++;}
 public static void main(String[]args)throws Exception{
  for(int width:new int[]{8,10,13,15}){
   StringBuilder row=new StringBuilder("1700000000000,sample");
   for(int i=2;i<width;i++)row.append(",").append(i);
   StringWriter out=new StringWriter();CsvCompat.convert(new StringReader(row+"\n"),out);
   String[] cells=out.toString().trim().split(",",-1);
   check(cells.length==15);check(cells[0].equals("1700000000000"));
   check(cells[1].equals("sample"));check(cells[width-1].equals(""+(width-1)));
  }
  StringWriter quoted=new StringWriter();
  CsvCompat.convert(new StringReader("time_ms,phase,available_bytes\n1700000000000,\"a,b\",20\n"),quoted);
  check(quoted.toString().contains("\"a,b\""));check(quoted.toString().contains("2023-11-14T22:13:20Z"));
  boolean bad=false;try{CsvCompat.convert(new StringReader("1,2,3\n"),new StringWriter());}catch(IOException e){bad=true;}
  check(bad);
  System.out.println("CSV compatibility: "+count+"/"+count+" PASS");
 }
}
