package org.viapivov.exposer.advice;

import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.security.ProtectionDomain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.viapivov.exposer.container.WeakCollection;

import javassist.ByteArrayClassPath;
import javassist.CannotCompileException;
import javassist.ClassClassPath;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.CtConstructor;
import javassist.CtField;
import javassist.CtField.Initializer;
import javassist.LoaderClassPath;
import javassist.Modifier;
import javassist.NotFoundException;

class TargetClassTransformer implements ClassFileTransformer {

    private static final Logger LOGGER = LoggerFactory.getLogger(TargetClassTransformer.class);

    static final String RPC_INSTANCES = "__$RPC_INSTANCES__";
    private static final Class<?> TARGET_COLLECTION = WeakCollection.class;

    private final String fqn;
    private final String internalName;

    TargetClassTransformer(String fqn) {
        this.fqn = fqn;
        this.internalName = fqn.replace('.', '/');
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
            ProtectionDomain protectionDomain, byte[] classfileBuffer) throws IllegalClassFormatException {
        if (!internalName.equals(className)) {
            return null;
        }
        LOGGER.debug("[{}] Transformation begins", fqn);

        ClassPool pool = new ClassPool(true);
        if (loader != null) {
            pool.appendClassPath(new LoaderClassPath(loader));
        }
        pool.appendClassPath(new ClassClassPath(TARGET_COLLECTION));
        if (classfileBuffer != null) {
            pool.insertClassPath(new ByteArrayClassPath(fqn, classfileBuffer));
        } else if (classBeingRedefined != null) {
            pool.insertClassPath(new ClassClassPath(classBeingRedefined));
        }

        CtClass klass = null;
        try {
            klass = pool.get(fqn);
            CtClass collectionType = pool.get(TARGET_COLLECTION.getName());

            CtField collectionField = new CtField(collectionType, RPC_INSTANCES, klass);
            collectionField.setModifiers(Modifier.STATIC | Modifier.PUBLIC | Modifier.FINAL);
            klass.addField(collectionField, Initializer.byNew(collectionType));

            String registrationCode = String.format("%s.add(this);", RPC_INSTANCES);
            for (CtConstructor constructor : klass.getDeclaredConstructors()) {
                if (constructor.callsSuper()) {
                    constructor.insertAfter(registrationCode);
                }
            }

            byte[] newBytes = klass.toBytecode();
            LOGGER.debug("[{}] Transformation complete", fqn);
            return newBytes;
        } catch (NotFoundException nfe) {
            LOGGER.error("[{}] Transformation failed: class not found", fqn, nfe);
            throw new RuntimeException("Class " + fqn + " not found", nfe);
        } catch (IOException | CannotCompileException e) {
            LOGGER.error("[{}] Transformation failed", fqn, e);
            throw new AdviceInternalError(e);
        } finally {
            if (klass != null) {
                klass.detach();
            }
        }
    }
}
