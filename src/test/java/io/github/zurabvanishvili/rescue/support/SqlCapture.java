package io.github.zurabvanishvili.rescue.support;

import net.ttddyy.dsproxy.ExecutionInfo;
import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Records every JDBC execution (one entry per round trip: execute, executeQuery or executeBatch) that goes through
 * the application's DataSource. Used by tests and the benchmark to count statements and batches.
 */
public class SqlCapture implements QueryExecutionListener {

    public record Execution(String sql, boolean batch, int batchSize) {

        public boolean isInsertInto(String table) {
            return sql.toLowerCase(Locale.ROOT).startsWith("insert into " + table);
        }

        public boolean isSelect() {
            return sql.toLowerCase(Locale.ROOT).startsWith("select");
        }
    }

    private final List<Execution> executions = new ArrayList<>();

    @Override
    public void beforeQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
    }

    @Override
    public synchronized void afterQuery(ExecutionInfo execInfo, List<QueryInfo> queryInfoList) {
        String sql = queryInfoList.isEmpty() ? "" : queryInfoList.get(0).getQuery().strip();
        executions.add(new Execution(sql, execInfo.isBatch(), execInfo.isBatch() ? execInfo.getBatchSize() : 1));
    }

    public synchronized void reset() {
        executions.clear();
    }

    public synchronized List<Execution> executions() {
        return List.copyOf(executions);
    }

    public synchronized int count() {
        return executions.size();
    }

    public synchronized List<String> sql() {
        return executions.stream().map(Execution::sql).toList();
    }
}
