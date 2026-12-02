package com.jbatomic.sms;
import java.util.*;
import java.util.function.ToLongFunction;
final class IncomingMerge {
    static <T> List<T> missing(Collection<T> snapshot,Collection<T> arrivals,ToLongFunction<T> key){
        Set<Long> known=new HashSet<>();for(T item:snapshot)known.add(key.applyAsLong(item));
        List<T> result=new ArrayList<>();for(T item:arrivals)if(known.add(key.applyAsLong(item)))result.add(item);return result;
    }
}