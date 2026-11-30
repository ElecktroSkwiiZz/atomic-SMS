package com.jbatomic.sms;
import java.io.*;
import java.util.Arrays;
public final class BoundedInputTest {
 public static void main(String[] args)throws Exception{
  byte[] input={1,2,3,4,5};
  if(!Arrays.equals(BoundedInput.read(new ByteArrayInputStream(input),3),new byte[]{1,2,3}))throw new AssertionError("limit");
  if(!Arrays.equals(BoundedInput.read(new ByteArrayInputStream(input),10),input))throw new AssertionError("short input");
  if(BoundedInput.read(new ByteArrayInputStream(input),0).length!=0)throw new AssertionError("zero");
  System.out.println("BoundedInput tests passed");
 }
}
