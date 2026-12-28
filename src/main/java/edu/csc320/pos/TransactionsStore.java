package edu.csc320.pos;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

/** Read-only report queries; tender rows never multiply order totals. */
public final class TransactionsStore {
    private final Connection db;
    public TransactionsStore(Connection db){this.db=db;}
    public record Choice(int id,String name){@Override public String toString(){return name;}}
    public record Filter(ReportDateFilter.Period period,String search,Integer customer,
                         String status,String payment,String service,Integer staff){}
    public record Row(Models.SaleSummary sale,String phone,String payment,int items,double discount){}
    public record Summary(long count,long active,double sales,double discounts){
        public double average(){return count==0?0:sales/count;}
    }
    public List<Choice> customers() throws SQLException{return choices("SELECT id,name || CASE WHEN phone='' THEN '' ELSE ' · ' || phone END FROM customers ORDER BY name");}
    public List<Choice> staff() throws SQLException{return choices("SELECT id,name FROM users ORDER BY name");}
    private List<Choice> choices(String sql)throws SQLException{
        List<Choice> result=new ArrayList<>();
        try(var s=db.createStatement();var r=s.executeQuery(sql)){while(r.next())result.add(new Choice(r.getInt(1),r.getString(2)));}
        return result;
    }
    public List<Row> rows(Filter f)throws SQLException{
        StringBuilder sql=new StringBuilder("""
            SELECT o.id,COALESCE(o.completed_at,o.created_at),COALESCE(u.name,'—'),
            COALESCE(t.name,'Fast Sale'),COALESCE(c.name,''),o.total,o.status,COALESCE(t.floor,''),
            COALESCE(c.phone,''),COALESCE(o.payment_method,'—'),
            COALESCE((SELECT SUM(quantity) FROM order_items WHERE order_id=o.id),0),
            COALESCE(o.discount,0)+COALESCE((SELECT SUM(discount) FROM order_items WHERE order_id=o.id),0)
            FROM orders o LEFT JOIN users u ON u.id=o.user_id
            LEFT JOIN customers c ON c.id=o.customer_id LEFT JOIN dining_tables t ON t.id=o.table_id
            WHERE substr(COALESCE(o.completed_at,o.created_at),1,10) BETWEEN ? AND ?
            """);
        List<Object> args=new ArrayList<>(List.of(f.period.start().toString(),f.period.end().toString()));
        if(!f.search.isBlank()){
            sql.append(" AND (instr(lower(COALESCE(c.name,'')),lower(?))>0 OR instr(COALESCE(c.phone,''),?)>0 OR instr(CAST(o.id AS TEXT),?)>0)");
            args.add(f.search);args.add(f.search);args.add(f.search.replaceFirst("(?i)^(ticket\\s*)?#","").trim());
        }
        if(f.customer!=null){sql.append(f.customer==0?" AND o.customer_id IS NULL":" AND o.customer_id=?");if(f.customer!=0)args.add(f.customer);}
        if(f.staff!=null){sql.append(" AND o.user_id=?");args.add(f.staff);}
        if(f.status!=null){sql.append(" AND o.status=?");args.add(f.status);}
        if(f.payment!=null){
            sql.append(" AND (EXISTS(SELECT 1 FROM sale_payments p WHERE p.order_id=o.id AND p.method=?) OR o.payment_method=?)");
            args.add(f.payment);args.add(f.payment);
        }
        if(f.service!=null)sql.append(f.service.equals("Table")?" AND o.table_id IS NOT NULL":" AND o.table_id IS NULL");
        sql.append(" ORDER BY COALESCE(o.completed_at,o.created_at) DESC,o.id DESC");
        List<Row> result=new ArrayList<>();
        try(var s=db.prepareStatement(sql.toString())){
            for(int i=0;i<args.size();i++)s.setObject(i+1,args.get(i));
            try(var r=s.executeQuery()){while(r.next())result.add(new Row(
                new Models.SaleSummary(r.getInt(1),LocalDateTime.parse(r.getString(2)),r.getString(3),r.getString(4),r.getString(5),r.getDouble(6),r.getString(7),r.getString(8)),
                r.getString(9),r.getString(10),r.getInt(11),r.getDouble(12)));}
        }
        return result;
    }
    public static Summary summarize(List<Row> rows){
        long count=0,active=0;double sales=0,discounts=0;
        for(Row row:rows){
            if(row.sale.status().equals("OPEN"))active++;
            if(row.sale.status().equals("COMPLETED")){count++;sales+=row.sale.total();discounts+=row.discount;}
        }
        return new Summary(count,active,sales,discounts);
    }
}
