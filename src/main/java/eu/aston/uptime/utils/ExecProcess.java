package eu.aston.uptime.utils;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

import io.micronaut.scheduling.TaskExecutors;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Singleton
public class ExecProcess {

    private final static Logger LOGGER = LoggerFactory.getLogger("exec");

    private final Set<Process> activeProcesses = ConcurrentHashMap.newKeySet();
    private final ExecutorService ioExecutor;

    public static final boolean IS_WINDOWS = System.getProperty("os.name").toLowerCase().startsWith("windows");

    public ExecProcess(@Named(TaskExecutors.IO)ExecutorService ioExecutor) {
        this.ioExecutor = ioExecutor;
    }

    public String execBuilder(File workDir, List<String> arguments){
        StringBuilder out = new StringBuilder();
        execStream(workDir, arguments, (c)->out.append(c).append('\n'));
        return out.toString();
    }

    public void execStream(File workDir, List<String> arguments, Consumer<String> consumer){

        Process p = null;
        try {
            ProcessBuilder builder = new ProcessBuilder();
            List<String> osargs = new ArrayList<>();
            if (IS_WINDOWS) {
                osargs.add("cmd.exe");
                osargs.add("/c");
            }
            osargs.addAll(arguments);
            builder.command(osargs);
            builder.directory(workDir);
            builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
            builder.redirectError(ProcessBuilder.Redirect.PIPE);

            p = builder.start();

            // Register process immediately so we can kill it on shutdown.
            activeProcesses.add(p);

            // Close STDIN immediately.
            // This causes tasks waiting for input to fail/finish immediately instead of hanging forever.
            p.getOutputStream().close();

            final Process process = p;

            CompletableFuture<Void> stdoutFuture = CompletableFuture.runAsync(() -> {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    while (true) {

                        String l = br.readLine();
                        if (l == null)
                            break;
                        if (consumer != null) {
                            consumer.accept(l);
                        } else {
                            LOGGER.debug(l);
                        }
                    }
                } catch (Exception e) {
                    LOGGER.error("Error reading stdout", e);
                }
            }, ioExecutor);

            CompletableFuture<Void> stderrFuture = CompletableFuture.runAsync(() -> {
                try (BufferedReader br2 = new BufferedReader(new InputStreamReader(process.getErrorStream()))) {
                    while (true) {
                        String l = br2.readLine();
                        if (l == null)
                            break;
                        LOGGER.info("stderr: {}", l);
                    }
                } catch (Exception e) {
                    LOGGER.error("Error reading stderr", e);
                }
            }, ioExecutor);

            // Wait for exit (interruptible)
            int exitCode = p.waitFor();

            // Ensure streams are fully consumed before moving on.
            CompletableFuture.allOf(stdoutFuture, stderrFuture).join();

            if (exitCode != 0) {
                LOGGER.warn("exit code {}", exitCode);
                throw new RuntimeException("exit code " + exitCode);
            }
            p.destroy();
        } catch (InterruptedException e) {
            // If the Java thread is interrupted (e.g. task cancellation), kill the process.
            LOGGER.warn("Task interrupted, killing process...");
            if (p != null) p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new RuntimeException("Process interrupted", e);
        }catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            LOGGER.warn("call process error {} - {}", String.join(" ", arguments), e.getMessage());
            LOGGER.warn("call process stack", e);
        } finally {
            try {
                if(p!=null) {
                    activeProcesses.remove(p);
                    p.destroy();
                }
            } catch (Exception ignore) {
            }
        }
    }

    @PreDestroy
    void onShutdown() {
        if (!activeProcesses.isEmpty()) {
            LOGGER.info("Application shutting down: Killing {} active external processes...", activeProcesses.size());
            activeProcesses.forEach(p -> {
                if (p.isAlive()) {
                    p.destroyForcibly();
                }
            });
        }
    }

    public static void deepDelete(File dir, boolean includeDir) {
        for (File f : Optional.ofNullable(dir.listFiles()).orElse(new File[0])) {
            if (f.isDirectory()) {
                deepDelete(f, true);
            } else if (f.isFile()) {
                f.delete();
            }
        }
        if (includeDir) dir.delete();
    }

}
