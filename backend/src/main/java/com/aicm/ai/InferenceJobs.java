package com.aicm.ai;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.task.application.TaskException;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class InferenceJobs {
    private final OllamaChatModel model;
    @Autowired(required=false)
    private DeepSeekClient cloud;
    private final HttpServletRequest request;
    private final ConcurrentMap<Key,FutureTask<String>> jobs = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(3), work -> {
                Thread thread = new Thread(work, "aicm-inference");
                thread.setDaemon(true);
                return thread;
            });
    private record Key(String owner, UUID request) {}

    public InferenceJobs(OllamaChatModel model, HttpServletRequest request) {
        this.model = model;
        this.request = request;
    }

    boolean localOnly() { return cloud == null; }

    public String call(Prompt prompt, boolean image) {
        var user = (AccountPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        String id = request.getHeader("X-AI-Request");
        UUID uuid;
        try { uuid = id == null ? UUID.randomUUID() : UUID.fromString(id); }
        catch (IllegalArgumentException ex) {
            throw new TaskException("AI-REQUEST-ID", HttpStatus.BAD_REQUEST, "识别请求编号无效");
        }
        return await(user.id(), uuid, () -> cloud == null
                ? model.call(prompt).getResult().getOutput().getText()
                : cloud.complete(prompt), image ? 120000 : 90000);
    }

    String await(String owner, UUID id, Callable<String> work, long timeoutMs) {
        Key key = new Key(owner, id);
        FutureTask<String> task = new FutureTask<>(work);
        if (jobs.putIfAbsent(key, task) != null)
            throw new TaskException("AI-DUPLICATE", HttpStatus.CONFLICT, "正在处理该请求");
        try {
            pool.execute(task);
            return task.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ex) {
            throw new TaskException("AI-BUSY", HttpStatus.TOO_MANY_REQUESTS, "识别队列已满，输入已保留，请稍后重试。");
        } catch (TimeoutException ex) {
            throw new TaskException("AI-TIMEOUT", HttpStatus.GATEWAY_TIMEOUT, "识别超时，输入已保留。请缩短文字或裁剪截图后重试。");
        } catch (CancellationException ex) {
            throw cancelled();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw cancelled();
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof TaskException failure) throw failure;
            throw new IllegalStateException("模型调用失败", ex.getCause());
        } finally {
            jobs.remove(key, task);
            task.cancel(true);
            pool.remove(task);
        }
    }

    public boolean cancel(String owner, UUID id) {
        var task = jobs.get(new Key(owner, id));
        return task != null && task.cancel(true);
    }

    private TaskException cancelled() {
        return new TaskException("AI-CANCELLED", HttpStatus.CONFLICT, "已取消识别，输入已保留。");
    }

    @PreDestroy
    void close() {
        jobs.values().forEach(job -> job.cancel(true));
        pool.shutdownNow();
    }
}
