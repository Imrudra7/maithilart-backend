package in.maithilart.common.aspect;

import in.maithilart.common.annotation.Loggable;
import in.maithilart.common.logging.LogPayloadFormatter;
import in.maithilart.common.logging.MaithilLoggingProperties;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;

/**
 * Standardized call-flow tracer across Controller -> Service -> FeignClient (and optional Repository)
 * plus explicit @Loggable methods. Logs method name, masked inputs, masked outputs, call depth,
 * execution time, and deduplicated exception details.
 */
public class LoggingAspect implements MethodInterceptor {

    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    private static final ThreadLocal<Integer> CALL_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Throwable> LAST_LOGGED_EXCEPTION = new ThreadLocal<>();

    @SuppressWarnings("unchecked")
    private static final Class<? extends Annotation> FEIGN_CLIENT_ANNOTATION =
            (Class<? extends Annotation>) loadOptionalClass("org.springframework.cloud.openfeign.FeignClient");
    private static final Class<?> SPRING_DATA_REPOSITORY =
            loadOptionalClass("org.springframework.data.repository.Repository");

    private final MaithilLoggingProperties properties;
    private final LogPayloadFormatter formatter;
    private final ParameterNameDiscoverer paramNameDiscoverer = new DefaultParameterNameDiscoverer();

    public LoggingAspect(MaithilLoggingProperties properties, LogPayloadFormatter formatter) {
        this.properties = properties;
        this.formatter = formatter;
    }

    private static Class<?> loadOptionalClass(String name) {
        try {
            return ClassUtils.forName(name, LoggingAspect.class.getClassLoader());
        } catch (Throwable ex) {
            return null;
        }
    }

    public static void resetThreadCallStack() {
        CALL_DEPTH.remove();
        LAST_LOGGED_EXCEPTION.remove();
    }

    private static boolean isRepositoryClass(Class<?> targetClass) {
        return SPRING_DATA_REPOSITORY != null && SPRING_DATA_REPOSITORY.isAssignableFrom(targetClass);
    }

    public static StaticMethodMatcherPointcut createPointcut(MaithilLoggingProperties properties) {
        return new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> targetClass) {
                if (targetClass == null || method.isBridge() || method.isSynthetic() || method.getDeclaringClass() == Object.class) {
                    return false;
                }
                String pkg = targetClass.getPackageName();
                if (!pkg.startsWith("in.maithilart")) {
                    return false;
                }
                if (pkg.startsWith("in.maithilart.common.logging")
                        || pkg.startsWith("in.maithilart.common.aspect")
                        || pkg.startsWith("in.maithilart.common.security")
                        || pkg.startsWith("in.maithilart.common.observability")
                        || pkg.contains(".security")
                        || pkg.contains(".filter")
                        || pkg.startsWith("in.maithilart.batch.scheduler")) {
                    return false;
                }
                String clsName = targetClass.getName();
                if (clsName.contains("Filter")) {
                    return false;
                }
                if (AnnotatedElementUtils.hasAnnotation(method, Scheduled.class)) {
                    return false;
                }
                if (AnnotatedElementUtils.hasAnnotation(method, Loggable.class)) {
                    return true;
                }
                if (AnnotatedElementUtils.hasAnnotation(targetClass, RestController.class)
                        || AnnotatedElementUtils.hasAnnotation(targetClass, Controller.class)
                        || AnnotatedElementUtils.hasAnnotation(targetClass, Service.class)) {
                    return true;
                }
                if (FEIGN_CLIENT_ANNOTATION != null && AnnotatedElementUtils.hasAnnotation(targetClass, FEIGN_CLIENT_ANNOTATION)) {
                    return true;
                }
                return properties.isLogRepositories() && isRepositoryClass(targetClass);
            }
        };
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        if (!properties.isEnabled() || !properties.isTraceMethods()) {
            return invocation.proceed();
        }

        Method method = invocation.getMethod();
        Object target = invocation.getThis();
        Class<?> targetClass = target != null ? AopUtils.getTargetClass(target) : method.getDeclaringClass();
        Method specificMethod = AopUtils.getMostSpecificMethod(method, targetClass);

        if (isRepositoryClass(targetClass) && !properties.isLogRepositories()) {
            return invocation.proceed();
        }

        Loggable loggable = AnnotatedElementUtils.findMergedAnnotation(specificMethod, Loggable.class);
        boolean logInput = loggable != null ? loggable.input() : properties.isLogArgs();
        boolean logOutput = loggable != null ? loggable.output() : properties.isLogResult();
        boolean logErrors = loggable == null || loggable.logExceptions();

        String className = targetClass.getSimpleName();
        if (className.startsWith("$Proxy") && method.getDeclaringClass() != null) {
            className = method.getDeclaringClass().getSimpleName();
        }
        String callLabel = className + "." + method.getName();

        int depth = CALL_DEPTH.get();
        CALL_DEPTH.set(depth + 1);
        MDC.put("callDepth", String.valueOf(depth + 1));

        String indent = depth <= 0 ? "" : "  ".repeat(Math.min(depth, 8));
        String enterArrow = depth == 0 ? "--> ENTER " : "|-> ENTER ";
        String exitArrow = depth == 0 ? "<-- EXIT  " : "<-| EXIT  ";

        if (logInput) {
            String[] paramNames = paramNameDiscoverer.getParameterNames(specificMethod);
            String argsStr = formatter.formatArgs(paramNames, invocation.getArguments());
            log.info("{}{}{} | in={}", indent, enterArrow, callLabel, argsStr);
        } else {
            log.info("{}{}{}()", indent, enterArrow, callLabel);
        }

        long startMs = System.currentTimeMillis();
        try {
            Object result = invocation.proceed();
            long elapsedMs = System.currentTimeMillis() - startMs;
            boolean slow = elapsedMs >= properties.getSlowThresholdMs();
            String slowTag = slow ? " [SLOW]" : "";

            if (logOutput) {
                String outStr = method.getReturnType().equals(Void.TYPE)
                        ? "void"
                        : formatter.formatResult(result);
                if (slow) {
                    log.warn("{}{}{}{} ({} ms) | out={}", indent, exitArrow, callLabel, slowTag, elapsedMs, outStr);
                } else {
                    log.info("{}{}{} ({} ms) | out={}", indent, exitArrow, callLabel, elapsedMs, outStr);
                }
            } else if (slow) {
                log.warn("{}{}{}{} ({} ms)", indent, exitArrow, callLabel, slowTag, elapsedMs);
            } else {
                log.info("{}{}{} ({} ms)", indent, exitArrow, callLabel, elapsedMs);
            }
            return result;
        } catch (Throwable ex) {
            long elapsedMs = System.currentTimeMillis() - startMs;
            if (logErrors) {
                Throwable prev = LAST_LOGGED_EXCEPTION.get();
                if (prev != ex) {
                    LAST_LOGGED_EXCEPTION.set(ex);
                    log.error("{}[ERROR] {} ({} ms) | {}: {}", indent, callLabel, elapsedMs,
                            ex.getClass().getSimpleName(), ex.getMessage());
                } else {
                    log.debug("{}[PROPAGATE] {} ({} ms) | {}", indent, callLabel, elapsedMs,
                            ex.getClass().getSimpleName());
                }
            }
            throw ex;
        } finally {
            if (depth <= 0) {
                CALL_DEPTH.remove();
                MDC.put("callDepth", "0");
            } else {
                CALL_DEPTH.set(depth);
                MDC.put("callDepth", String.valueOf(depth));
            }
        }
    }
}
