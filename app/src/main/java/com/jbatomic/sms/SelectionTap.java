package com.jbatomic.sms;
/** Small, independently tested decision logic for selection-mode taps. */
final class SelectionTap {
    static boolean withinSlop(float dx,float dy,int slop){return Math.abs(dx)<=slop&&Math.abs(dy)<=slop;}
    static boolean sameRow(int start,int end,long startId,long endId){return start>=0&&end>=0&&startId>=0&&startId==endId;}
}