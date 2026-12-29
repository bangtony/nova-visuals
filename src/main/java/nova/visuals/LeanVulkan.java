package nova.visuals;

import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.VulkanUtils;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkClearAttachment;
import org.lwjgl.vulkan.VkClearRect;
import org.lwjgl.vulkan.VkCommandBuffer;

/**
 * Lean for a game on Vulkan. The game ends the drawing after each small thing and lets the whole card finish and empty its caches,
 * even when the next thing goes on the same picture. Here the drawing stays open until something else is asked. Inside of one drawing
 * the card keeps the order by itself.
 */
final class LeanVulkan {
    private static final VarHandle PASS,BUFFER,DEVICE,MARKS,SEMAPHORE,DONE,NOW;
    static {
        VarHandle pass=null,buffer=null,device=null,marks=null,semaphore=null,done=null,now=null;
        try {
            var type=VulkanCommandEncoder.class;
            var inside=MethodHandles.privateLookupIn(type,MethodHandles.lookup());
            buffer=inside.findVarHandle(type,"currentCommandBuffer",VkCommandBuffer.class);
            device=inside.findVarHandle(type,"device",VulkanDevice.class);
            marks=inside.findVarHandle(type,"checkpointStorage",CheckpointExtension.CheckpointStorage.class);
            semaphore=inside.findVarHandle(type,"submitSemaphore",long.class);
            done=inside.findVarHandle(type,"completedSubmitIndex",long.class);
            now=inside.findVarHandle(type,"currentSubmitIndex",long.class);
            pass=inside.findVarHandle(type,"currentRenderPass",VulkanRenderPass.class);
        } catch(ReflectiveOperationException | RuntimeException e) { System.err.println("[Nova Visuals] The game keeps its own way on Vulkan: "+e); }
        PASS=pass;
        BUFFER=buffer;
        DEVICE=device;
        MARKS=marks;
        SEMAPHORE=semaphore;
        DONE=done;
        NOW=now;
    }
    private LeanVulkan() {}

    /** Ended for the game, open for the card. */
    private static VulkanCommandEncoder held;
    private static VulkanRenderPass last;
    private static RenderPassDescriptor current;
    private static boolean ending;

    static VulkanRenderPass begin(VulkanCommandEncoder encoder,RenderPassDescriptor next) {
        if(held!=encoder || !same(current,next)) {
            current=next;
            return null;
        }
        var area=next.renderArea();
        var view=next.colorAttachments().isEmpty()?next.depthAttachment().textureView():null;
        for(var one:next.colorAttachments()) if(one!=null) view=one.textureView();
        var pass=new VulkanRenderPass((VulkanDevice)DEVICE.get(encoder),encoder,(VkCommandBuffer)BUFFER.get(encoder),(CheckpointExtension.CheckpointStorage)MARKS.get(encoder),
                area,view==null?0:view.getWidth(0),view==null?0:view.getHeight(0),next.depthAttachment()!=null,next.label());
        PASS.set(encoder,pass);
        held=null;
        last=null;
        current=next;
        return pass;
    }
    private static boolean same(RenderPassDescriptor a,RenderPassDescriptor b) {
        var before=a.colorAttachments();
        var after=b.colorAttachments();
        if(before.size()!=after.size() || !a.renderArea().equals(b.renderArea())) return false;
        for(int i=0;i<before.size();i++) {
            var one=before.get(i);
            var two=after.get(i);
            if(one==null || two==null) {
                if(one!=two) return false;
            } else if(one.textureView()!=two.textureView() || two.clearValue().isPresent()) return false;
        }
        var one=a.depthAttachment();
        var two=b.depthAttachment();
        return one==null || two==null?one==two:one.textureView()==two.textureView() && two.clearValue().isEmpty();
    }
    /** True when the end can wait. */
    static boolean end(VulkanCommandEncoder encoder) {
        if(ending || !Lean.joins() || PASS==null || current==null) return false;
        var pass=(VulkanRenderPass)PASS.get(encoder);
        if(pass==null) return false;
        held=encoder;
        last=pass;
        PASS.set(encoder,null);
        return true;
    }
    /** Anything but the same drawing comes: now it ends, in the way of the game. */
    static void flush() {
        if(held==null) return;
        var encoder=held;
        PASS.set(encoder,last);
        held=null;
        last=null;
        ending=true;
        try { encoder.submitRenderPass(); }
        finally { ending=false; }
    }
    /** The hand and the menu clear the depth between two drawings on the same picture. */
    static boolean clearDepth(VulkanCommandEncoder encoder,GpuTexture depth,double to) {
        if(held!=encoder || current.depthAttachment()==null || depth.getMipLevels()!=1) return false;
        var view=current.depthAttachment().textureView();
        var area=current.renderArea();
        if(view.texture()!=depth || area.x()!=0 || area.y()!=0 || area.width()!=depth.getWidth(0) || area.height()!=depth.getHeight(0)) return false;
        try(var stack=MemoryStack.stackPush()) {
            var what=VkClearAttachment.calloc(1,stack).aspectMask(VK12.VK_IMAGE_ASPECT_DEPTH_BIT);
            what.clearValue().depthStencil().depth((float)to);
            var where=VkClearRect.calloc(1,stack).baseArrayLayer(0).layerCount(1);
            where.rect().extent().set(area.width(),area.height());
            VK12.vkCmdClearAttachments((VkCommandBuffer)BUFFER.get(encoder),what,where);
        }
        return true;
    }

    // Each kind of memory asks several times in a frame whether the card is done with an old one. Once is enough.
    private static long asked=-1;
    /** null: the game asks itself. */
    static Boolean finished(VulkanCommandEncoder encoder,long index,long wait) {
        if(wait!=0 || !Lean.joins() || NOW==null) return null;
        long now=(long)NOW.get(encoder);
        if(index<=(long)DONE.get(encoder)) return Boolean.TRUE;
        if(index==now) return Boolean.FALSE;
        if(asked!=now) {
            asked=now;
            var device=(VulkanDevice)DEVICE.get(encoder);
            try(var stack=MemoryStack.stackPush()) {
                var value=stack.mallocLong(1);
                VulkanUtils.crashIfFailure(device,VK12.vkGetSemaphoreCounterValue(device.vkDevice(),(long)SEMAPHORE.get(encoder),value),"Failed to get semaphore value");
                if(value.get(0)>(long)DONE.get(encoder)) DONE.set(encoder,value.get(0));
            }
        }
        return index<=(long)DONE.get(encoder);
    }

    static void leave() {
        flush();
        current=null;
        asked=-1;
    }
}
