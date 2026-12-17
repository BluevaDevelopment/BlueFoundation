package net.blueva.foundation.scheduler;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

final class FoliaTaskHandle implements Scheduler.Task {
    private final Object task;
    private final boolean sync;

    FoliaTaskHandle(Object task, boolean sync) {
        this.task = task;
        this.sync = sync;
    }

    @Override
    public int id() {
        return -1;
    }

    @Override
    public boolean sync() {
        return sync;
    }

    @Override
    public boolean cancelled() {
        if (task == null) {
            return false;
        }
        try {
            Object value = method("isCancelled").invoke(task);
            return value instanceof Boolean && (Boolean) value;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void cancel() {
        if (task == null) {
            return;
        }
        try {
            method("cancel").invoke(task);
        } catch (Throwable ignored) {
            // Ignore cancellation failures from retired entity schedulers.
        }
    }

    /** Folia's task implementations are not public, so the method has to come from a public interface. */
    private Method method(String name) throws NoSuchMethodException {
        for (Class<?> type = task.getClass(); type != null; type = type.getSuperclass()) {
            for (Class<?> contract : type.getInterfaces()) {
                if (!Modifier.isPublic(contract.getModifiers())) {
                    continue;
                }
                try {
                    return contract.getMethod(name);
                } catch (NoSuchMethodException ignored) {
                }
            }
        }
        return task.getClass().getMethod(name);
    }

    @Override
    public Object raw() {
        return task;
    }
}
