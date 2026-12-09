package edu.course.library;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

public final class CommandQueue {
    public record Result(LibraryCommand command, boolean success, String message) {}

    private final Queue<LibraryCommand> pending = new ArrayDeque<>();

    public void enqueue(LibraryCommand command) {
        pending.add(command);
    }

    /** 每条命令只出队一次；单条失败后继续处理后续借还。 */
    public List<Result> executeAll() {
        List<Result> results = new ArrayList<>();
        while (!pending.isEmpty()) {
            LibraryCommand command = pending.remove();
            try {
                command.execute();
                results.add(new Result(command, true, "成功"));
            } catch (RuntimeException failure) {
                results.add(new Result(command, false, failure.toString()));
            }
        }
        return List.copyOf(results);
    }
}
