package nova.visuals;

import java.lang.classfile.*;
import java.lang.constant.*;
import java.lang.instrument.*;
import java.security.ProtectionDomain;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Startup entry point for the vanilla 26.3 client. No Fabric or external libraries. */
public final class NovaVisuals implements ClassFileTransformer {
    private static final String KEYBOARD = "net/minecraft/client/KeyboardHandler";
    private static final String KEY_ARGS = "(JILnet/minecraft/client/input/KeyEvent;)";

    public static void premain(String args, Instrumentation java) {
        java.addTransformer(new NovaVisuals());
    }

    @Override public byte[] transform(ClassLoader loader, String name, Class<?> previous,
            ProtectionDomain source, byte[] bytes) {
        if (!KEYBOARD.equals(name) || previous!=null || loader==null) return null;
        try (var stream=loader.getResourceAsStream("version.json")) {
            if (stream==null || !Pattern.compile("\"id\"\\s*:\\s*\"26\\.3\"")
                    .matcher(new String(stream.readAllBytes(),StandardCharsets.UTF_8)).find()) {
                System.err.println("[Nova Visuals] This build requires Minecraft 26.3.");
                return null;
            }
            var classes = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                    ClassHierarchyResolver.ofResourceParsing(loader).cached()));
            ClassModel keyboard = classes.parse(bytes);
            MethodModel keyPress = keyboard.methods().stream()
                    .filter(m -> m.methodName().equalsString("keyPress")
                            && m.methodType().equalsString(KEY_ARGS+"V"))
                    .findFirst().orElseThrow();
            // Route the same single menu event as the Fabric adapter. All other input
            // continues through Minecraft's original handler, including key releases.
            var handler = new CodeTransform() {
                @Override public void atStart(CodeBuilder code) {
                    Label vanilla = code.newLabel();
                    code.lload(1).iload(3).aload(4)
                        .invokestatic(ClassDesc.of("nova.visuals.MenuKey"),"handle",
                                MethodTypeDesc.ofDescriptor(KEY_ARGS+"Z"))
                        .ifeq(vanilla).return_().labelBinding(vanilla);
                }
                @Override public void accept(CodeBuilder code,CodeElement element) {
                    code.with(element);
                }
            };
            byte[] result = classes.transformClass(keyboard,
                    ClassTransform.transformingMethodBodies(keyPress::equals,handler));
            System.out.println("[Nova Visuals] Standalone UI for Minecraft 26.3 ready");
            return result;
        } catch (Exception e) {
            System.err.println("[Nova Visuals] Cannot enable menu: "+e);
            return null;
        }
    }
}
