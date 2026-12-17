package org.viapivov.exposer.advice;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.security.ProtectionDomain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.viapivov.exposer.container.WeakCollection;

/**
 * Bytecode transformer built on the JDK 25 Class-File API ({@code java.lang.classfile}, JEP 484)
 * with zero third-party bytecode dependencies.
 */
class TargetClassTransformer implements ClassFileTransformer {

    private static final Logger LOGGER = LoggerFactory.getLogger(TargetClassTransformer.class);

    static final String RPC_INSTANCES = "__$RPC_INSTANCES__";
    private static final ClassDesc COLLECTION_DESC = WeakCollection.class.describeConstable().orElseThrow();
    private static final MethodTypeDesc ADD_DESC = MethodTypeDesc.of(ConstantDescs.CD_boolean, ConstantDescs.CD_Object);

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
        LOGGER.debug("[{}] Transformation begins (JDK Class-File API)", fqn);

        byte[] sourceBytes = resolveClassBytes(loader, classBeingRedefined, classfileBuffer);
        ClassHierarchyResolver resolver = loader != null ?
                ClassHierarchyResolver.ofClassLoading(loader).orElse(ClassHierarchyResolver.defaultResolver()) :
                ClassHierarchyResolver.defaultResolver();
        ClassFile cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(resolver));
        ClassModel model = cf.parse(sourceBytes);
        ClassDesc ownerDesc = model.thisClass().asSymbol();

        boolean hasField = model.fields().stream()
                .anyMatch(f -> f.fieldName().equalsString(RPC_INSTANCES));
        boolean hasClinit = model.methods().stream()
                .anyMatch(m -> m.methodName().equalsString(ConstantDescs.CLASS_INIT_NAME) &&
                        m.methodType().equalsString("()V"));

        CodeTransform clinitTransform = new CodeTransform() {
            @Override
            public void atStart(CodeBuilder cb) {
                emitCollectionInit(cb, ownerDesc);
            }

            @Override
            public void accept(CodeBuilder cb, CodeElement element) {
                cb.with(element);
            }
        };

        CodeTransform initTransform = (cb, element) -> {
            if (element instanceof ReturnInstruction ret && ret.opcode() == Opcode.RETURN) {
                cb.getstatic(ownerDesc, RPC_INSTANCES, COLLECTION_DESC)
                        .aload(0)
                        .invokevirtual(COLLECTION_DESC, "add", ADD_DESC)
                        .pop();
            }
            cb.with(element);
        };

        ClassTransform classTransform = new ClassTransform() {
            @Override
            public void accept(ClassBuilder cb, ClassElement element) {
                if (element instanceof MethodModel method) {
                    if (method.methodName().equalsString(ConstantDescs.CLASS_INIT_NAME) &&
                            method.methodType().equalsString("()V")) {
                        cb.transformMethod(method, MethodTransform.transformingCode(clinitTransform));
                        return;
                    }
                    if (method.methodName().equalsString(ConstantDescs.INIT_NAME)) {
                        cb.transformMethod(method, MethodTransform.transformingCode(initTransform));
                        return;
                    }
                }
                cb.with(element);
            }

            @Override
            public void atEnd(ClassBuilder cb) {
                if (!hasField) {
                    cb.withField(
                            RPC_INSTANCES,
                            COLLECTION_DESC,
                            ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL | ClassFile.ACC_SYNTHETIC);
                }
                if (!hasClinit) {
                    cb.withMethodBody(
                            ConstantDescs.CLASS_INIT_NAME,
                            ConstantDescs.MTD_void,
                            ClassFile.ACC_STATIC,
                            code -> {
                                emitCollectionInit(code, ownerDesc);
                                code.return_();
                            });
                }
            }
        };

        byte[] transformed = cf.transformClass(model, classTransform);
        LOGGER.debug("[{}] Transformation complete (JDK Class-File API)", fqn);
        return transformed;
    }

    private byte[] resolveClassBytes(ClassLoader loader, Class<?> classBeingRedefined, byte[] classfileBuffer) {
        if (classfileBuffer != null) {
            return classfileBuffer;
        }
        String resourcePath = internalName + ".class";
        InputStream stream = null;
        if (classBeingRedefined != null) {
            stream = classBeingRedefined.getResourceAsStream("/" + resourcePath);
        }
        if (stream == null && loader != null) {
            stream = loader.getResourceAsStream(resourcePath);
        }
        if (stream == null) {
            throw new RuntimeException("Class bytecode not found for " + fqn);
        }
        try (InputStream in = stream) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new AdviceInternalError(e);
        }
    }

    private static void emitCollectionInit(CodeBuilder cb, ClassDesc ownerDesc) {
        cb.new_(COLLECTION_DESC)
                .dup()
                .invokespecial(COLLECTION_DESC, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void)
                .putstatic(ownerDesc, RPC_INSTANCES, COLLECTION_DESC);
    }
}
