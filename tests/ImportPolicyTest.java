package org.relay.home;
import java.io.*;
import java.nio.file.*;
public final class ImportPolicyTest {
    static int checks;
    static void check(boolean b){if(!b)throw new AssertionError("policy check "+checks);checks++;}
    interface Trial{void run()throws IOException;}
    static void refuse(Trial t)throws IOException{try{t.run();throw new AssertionError("accepted");}catch(IOException e){checks++;}}
    public static void main(String[] args)throws Exception{
        check(ImportBudget.FILE_LIMIT==4294967296L);
        check(ImportBudget.BATCH_LIMIT==8589934592L);
        check(ImportBudget.RESERVE==536870912L);
        for(int n:new int[]{-1,0,129,Integer.MAX_VALUE})check(!ImportBudget.acceptsCount(n));
        check(ImportBudget.acceptsCount(1));check(ImportBudget.acceptsCount(128));
        ImportBudget b=new ImportBudget(ImportBudget.FILE_LIMIT,ImportBudget.BATCH_LIMIT,128,ImportBudget.RESERVE,()->Long.MAX_VALUE);
        b.begin(ImportBudget.FILE_LIMIT);check(b.room(0)==ImportBudget.FILE_LIMIT);
        check(b.request(ImportBudget.FILE_LIMIT,131072)==1);
        check(b.request(ImportBudget.FILE_LIMIT-1,131072)==2);
        refuse(()->b.begin(ImportBudget.FILE_LIMIT+1));
        refuse(()->b.begin(Long.MAX_VALUE));
        ImportBudget declared=new ImportBudget(100,100,3,0,()->Long.MAX_VALUE);
        declared.begin(1);check(declared.room(0)==1);check(declared.request(0,131072)==2);refuse(()->declared.received(0,2));check(declared.remaining()==98);
        declared.begin(0);check(declared.request(0,131072)==1);refuse(()->declared.received(0,1));check(declared.remaining()==97);
        declared.begin(-1);check(declared.room(0)==97);
        // Simulate the budget accounting for a multi-gigabyte stream without allocating it.
        long count=0;for(int i=0;i<32768;i++){b.received(count,131072);count+=131072;}
        check(b.remaining()==ImportBudget.FILE_LIMIT);check(b.room(count)==0);
        b.begin(ImportBudget.FILE_LIMIT);count=0;for(int i=0;i<32768;i++){b.received(count,131072);count+=131072;}
        check(b.remaining()==0);refuse(()->b.begin(0));
        ImportBudget space=new ImportBudget(100,100,2,ImportBudget.RESERVE,()->ImportBudget.RESERVE+10);
        space.space(10);check(true);refuse(()->space.space(11));
        ImportBudget attempts=new ImportBudget(100,100,128,0,()->Long.MAX_VALUE);
        for(int i=0;i<128;i++)attempts.begin(0);refuse(()->attempts.begin(0));
        System.out.println("Import policy checks: "+checks+" passed");
    }
}
