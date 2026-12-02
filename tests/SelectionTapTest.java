package com.jbatomic.sms;
public final class SelectionTapTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(SelectionTap.withinSlop(3,-4,8));check(!SelectionTap.withinSlop(0,9,8));check(!SelectionTap.withinSlop(-9,0,8));
        check(SelectionTap.sameRow(1,1,42,42));check(SelectionTap.sameRow(1,2,42,42));check(!SelectionTap.sameRow(1,1,42,43));check(!SelectionTap.sameRow(-1,1,42,42));check(!SelectionTap.sameRow(0,0,-1,-1));
        System.out.println("Selection gesture tests passed");
    }
}