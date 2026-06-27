package com.enterprise.banking.config;

import com.enterprise.banking.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

@Aspect
@Component
@RequiredArgsConstructor
@Slf4j
public class AuditAspect {

    private final AuditService auditService;

    @Around("@annotation(com.enterprise.banking.config.Auditable)")
    public Object auditMethod(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Auditable auditable = signature.getMethod().getAnnotation(Auditable.class);
        long start = System.currentTimeMillis();

        try {
            Object result = joinPoint.proceed();
            long duration = System.currentTimeMillis() - start;
            log.debug("Auditable method {} completed in {}ms", signature.getName(), duration);
            return result;
        } catch (Throwable ex) {
            auditService.logFailure(
                    auditable.action().isEmpty() ? signature.getName().toUpperCase() : auditable.action(),
                    auditable.entity(),
                    null,
                    ex.getMessage()
            );
            throw ex;
        }
    }
}
