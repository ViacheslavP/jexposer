package org.viapivov.exposer.advice;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.IllegalClassFormatException;
import java.security.ProtectionDomain;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.viapivov.exposer.container.WeakCollection;

class TargetClassTransformer implements ClassFileTransformer {

    private static final Logger LOGGER = LoggerFactory.getLogger(TargetClassTransformer.class);

    static final String RPC_INSTANCES = "__$RPC_INSTANCES__";
    private static final String COLLECTION_INTERNAL = Type.getInternalName(WeakCollection.class);
    private static final String COLLECTION_DESCRIPTOR = Type.getDescriptor(WeakCollection.class);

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

        byte[] sourceBytes = resolveClassBytes(loader, classBeingRedefined, classfileBuffer);
        ClassReader reader = new ClassReader(sourceBytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        InstanceTrackingClassVisitor visitor = new InstanceTrackingClassVisitor(writer, internalName);
        reader.accept(visitor, 0);

        byte[] transformed = writer.toByteArray();
        LOGGER.debug("[{}] Transformation complete", fqn);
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

    private static final class InstanceTrackingClassVisitor extends ClassVisitor {

        private final String owner;
        private boolean hasField;
        private boolean hasClinit;

        private InstanceTrackingClassVisitor(ClassVisitor cv, String owner) {
            super(Opcodes.ASM9, cv);
            this.owner = owner;
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
            if (RPC_INSTANCES.equals(name)) {
                hasField = true;
            }
            return super.visitField(access, name, descriptor, signature, value);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
            if ("<clinit>".equals(name) && "()V".equals(descriptor)) {
                hasClinit = true;
                return new ClinitInitializerVisitor(mv, owner);
            }
            if ("<init>".equals(name)) {
                return new ConstructorRegistrationVisitor(mv, owner);
            }
            return mv;
        }

        @Override
        public void visitEnd() {
            if (!hasField) {
                FieldVisitor fv = super.visitField(
                        Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                        RPC_INSTANCES,
                        COLLECTION_DESCRIPTOR,
                        null,
                        null);
                if (fv != null) {
                    fv.visitEnd();
                }
            }
            if (!hasClinit) {
                MethodVisitor mv = super.visitMethod(
                        Opcodes.ACC_STATIC,
                        "<clinit>",
                        "()V",
                        null,
                        null);
                if (mv != null) {
                    mv.visitCode();
                    emitCollectionInit(mv, owner);
                    mv.visitInsn(Opcodes.RETURN);
                    mv.visitMaxs(2, 0);
                    mv.visitEnd();
                }
            }
            super.visitEnd();
        }
    }

    private static final class ClinitInitializerVisitor extends MethodVisitor {

        private final String owner;

        private ClinitInitializerVisitor(MethodVisitor mv, String owner) {
            super(Opcodes.ASM9, mv);
            this.owner = owner;
        }

        @Override
        public void visitCode() {
            super.visitCode();
            emitCollectionInit(mv, owner);
        }
    }

    private static final class ConstructorRegistrationVisitor extends MethodVisitor {

        private final String owner;

        private ConstructorRegistrationVisitor(MethodVisitor mv, String owner) {
            super(Opcodes.ASM9, mv);
            this.owner = owner;
        }

        @Override
        public void visitInsn(int opcode) {
            if (opcode == Opcodes.RETURN) {
                mv.visitFieldInsn(Opcodes.GETSTATIC, owner, RPC_INSTANCES, COLLECTION_DESCRIPTOR);
                mv.visitVarInsn(Opcodes.ALOAD, 0);
                mv.visitMethodInsn(
                        Opcodes.INVOKEVIRTUAL,
                        COLLECTION_INTERNAL,
                        "add",
                        "(Ljava/lang/Object;)Z",
                        false);
                mv.visitInsn(Opcodes.POP);
            }
            super.visitInsn(opcode);
        }
    }

    private static void emitCollectionInit(MethodVisitor mv, String owner) {
        mv.visitTypeInsn(Opcodes.NEW, COLLECTION_INTERNAL);
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, COLLECTION_INTERNAL, "<init>", "()V", false);
        mv.visitFieldInsn(Opcodes.PUTSTATIC, owner, RPC_INSTANCES, COLLECTION_DESCRIPTOR);
    }
}
