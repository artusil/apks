/* Software-driver integration smoke test. Does not use Minecraft or VulkanMod. */
#include <vulkan/vulkan.h>
#include <GLFW/glfw3.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#define VKCHECK(x) do { VkResult r_=(x); if(r_ != VK_SUCCESS) { fprintf(stderr, "%s: %d at %d\n", #x, r_, __LINE__); exit(1); } } while(0)
#define CHECK(x) do { if(!(x)) { fprintf(stderr, "check failed %s at %d\n", #x, __LINE__); exit(1); } } while(0)
static uint32_t memory_type(VkPhysicalDevice p, uint32_t allowed, VkMemoryPropertyFlags flags) {
    VkPhysicalDeviceMemoryProperties props; vkGetPhysicalDeviceMemoryProperties(p, &props);
    for (uint32_t i=0;i<props.memoryTypeCount;i++)
        if ((allowed & (1u<<i)) && (props.memoryTypes[i].propertyFlags & flags) == flags) return i;
    fprintf(stderr, "no matching memory type\n"); exit(1);
}
int main(void) {
    unsigned char pixels[16];
    CHECK(glfwInit()); glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
    GLFWwindow *w=glfwCreateWindow(2,2,"bridge smoke",NULL,NULL); CHECK(w);
    glfwMakeContextCurrent(w); glDisable(GL_DITHER); glClearColor(1,0,0,1); glClear(GL_COLOR_BUFFER_BIT);
    glPixelStorei(GL_PACK_ALIGNMENT,1); glReadPixels(0,0,2,2,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
    CHECK(glGetError()==GL_NO_ERROR); CHECK(pixels[0]==255 && pixels[1]==0 && pixels[3]==255);
    VkInstance instance; VkInstanceCreateInfo ic={.sType=VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO};
    VKCHECK(vkCreateInstance(&ic,NULL,&instance));
    uint32_t n=0; VKCHECK(vkEnumeratePhysicalDevices(instance,&n,NULL)); CHECK(n>0);
    VkPhysicalDevice *devices=calloc(n,sizeof(*devices)); CHECK(devices); VKCHECK(vkEnumeratePhysicalDevices(instance,&n,devices));
    VkPhysicalDevice physical=devices[0]; free(devices);
    uint32_t qn=0; vkGetPhysicalDeviceQueueFamilyProperties(physical,&qn,NULL); CHECK(qn>0);
    VkQueueFamilyProperties *qprops=calloc(qn,sizeof(*qprops)); CHECK(qprops);
    vkGetPhysicalDeviceQueueFamilyProperties(physical,&qn,qprops);
    uint32_t qi=0; while(qi<qn && !(qprops[qi].queueFlags & VK_QUEUE_GRAPHICS_BIT)) qi++;
    free(qprops); CHECK(qi<qn);
    float priority=1; VkDeviceQueueCreateInfo qc={.sType=VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO,.queueFamilyIndex=qi,.queueCount=1,.pQueuePriorities=&priority};
    VkDeviceCreateInfo dc={.sType=VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO,.queueCreateInfoCount=1,.pQueueCreateInfos=&qc};
    VkDevice dev; VKCHECK(vkCreateDevice(physical,&dc,NULL,&dev)); VkQueue queue; vkGetDeviceQueue(dev,qi,0,&queue);
    VkBufferCreateInfo bc={.sType=VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO,.size=32,.usage=VK_BUFFER_USAGE_TRANSFER_SRC_BIT|VK_BUFFER_USAGE_TRANSFER_DST_BIT,.sharingMode=VK_SHARING_MODE_EXCLUSIVE};
    VkBuffer buf; VKCHECK(vkCreateBuffer(dev,&bc,NULL,&buf)); VkMemoryRequirements req; vkGetBufferMemoryRequirements(dev,buf,&req);
    VkMemoryAllocateInfo ba={.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,.allocationSize=req.size,.memoryTypeIndex=memory_type(physical,req.memoryTypeBits,VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT|VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)};
    VkDeviceMemory bm; VKCHECK(vkAllocateMemory(dev,&ba,NULL,&bm)); VKCHECK(vkBindBufferMemory(dev,buf,bm,0));
    void *map; VKCHECK(vkMapMemory(dev,bm,0,32,0,&map)); memcpy(map,pixels,16); memset((char*)map+16,0,16); vkUnmapMemory(dev,bm);
    VkImageCreateInfo imc={.sType=VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO,.imageType=VK_IMAGE_TYPE_2D,.format=VK_FORMAT_R8G8B8A8_UNORM,.extent={2,2,1},.mipLevels=1,.arrayLayers=1,.samples=VK_SAMPLE_COUNT_1_BIT,.tiling=VK_IMAGE_TILING_OPTIMAL,.usage=VK_IMAGE_USAGE_TRANSFER_DST_BIT|VK_IMAGE_USAGE_TRANSFER_SRC_BIT,.sharingMode=VK_SHARING_MODE_EXCLUSIVE,.initialLayout=VK_IMAGE_LAYOUT_UNDEFINED};
    VkImage image; VKCHECK(vkCreateImage(dev,&imc,NULL,&image)); vkGetImageMemoryRequirements(dev,image,&req);
    VkMemoryAllocateInfo ia={.sType=VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO,.allocationSize=req.size,.memoryTypeIndex=memory_type(physical,req.memoryTypeBits,0)};
    VkDeviceMemory mem; VKCHECK(vkAllocateMemory(dev,&ia,NULL,&mem)); VKCHECK(vkBindImageMemory(dev,image,mem,0));
    VkCommandPoolCreateInfo pc={.sType=VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO,.queueFamilyIndex=qi}; VkCommandPool pool; VKCHECK(vkCreateCommandPool(dev,&pc,NULL,&pool));
    VkCommandBufferAllocateInfo ca={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO,.commandPool=pool,.level=VK_COMMAND_BUFFER_LEVEL_PRIMARY,.commandBufferCount=1};
    VkCommandBuffer cmd; VKCHECK(vkAllocateCommandBuffers(dev,&ca,&cmd)); VkCommandBufferBeginInfo begin={.sType=VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO}; VKCHECK(vkBeginCommandBuffer(cmd,&begin));
    VkImageMemoryBarrier bar={.sType=VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER,.oldLayout=VK_IMAGE_LAYOUT_UNDEFINED,.newLayout=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,.srcQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.image=image,.subresourceRange={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1},.dstAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT};
    vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,0,NULL,0,NULL,1,&bar);
    VkBufferImageCopy region={.imageSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1},.imageExtent={2,2,1}};
    vkCmdCopyBufferToImage(cmd,buf,image,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,1,&region);
    bar.oldLayout=VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL; bar.newLayout=VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL; bar.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT; bar.dstAccessMask=VK_ACCESS_TRANSFER_READ_BIT;
    vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0,0,NULL,0,NULL,1,&bar);
    region.bufferOffset=16; vkCmdCopyImageToBuffer(cmd,image,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,buf,1,&region);
    VkBufferMemoryBarrier bb={.sType=VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER,.srcAccessMask=VK_ACCESS_TRANSFER_WRITE_BIT,.dstAccessMask=VK_ACCESS_HOST_READ_BIT,.srcQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.buffer=buf,.offset=16,.size=16};
    vkCmdPipelineBarrier(cmd,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_HOST_BIT,0,0,NULL,1,&bb,0,NULL);
    VKCHECK(vkEndCommandBuffer(cmd)); VkSubmitInfo submit={.sType=VK_STRUCTURE_TYPE_SUBMIT_INFO,.commandBufferCount=1,.pCommandBuffers=&cmd};
    VKCHECK(vkQueueSubmit(queue,1,&submit,VK_NULL_HANDLE)); VKCHECK(vkQueueWaitIdle(queue));
    VKCHECK(vkMapMemory(dev,bm,0,32,0,&map)); CHECK(memcmp(pixels,(char*)map+16,16)==0); vkUnmapMemory(dev,bm);
    vkDestroyCommandPool(dev,pool,NULL); vkDestroyImage(dev,image,NULL); vkFreeMemory(dev,mem,NULL); vkDestroyBuffer(dev,buf,NULL); vkFreeMemory(dev,bm,NULL);
    vkDestroyDevice(dev,NULL); vkDestroyInstance(instance,NULL); glfwDestroyWindow(w); glfwTerminate();
    puts("Real OpenGL-to-Vulkan software-driver round trip passed"); return 0;
}
