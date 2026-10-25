package com.github.fnar.minecraft.tag;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

public class TagMapper1_12 {

  public NBTBase map(Tag tag) {
    return switch (tag) {
      case IntTag intTag -> map(intTag);
      case StringTag stringTag -> map(stringTag);
      case CompoundTag compoundTag -> map(compoundTag);
      case ListTag listTag -> map(listTag);
    };
  }

  public NBTTagString map(StringTag stringTag) {
    return new NBTTagString(stringTag.getValue());
  }

  public NBTTagInt map(IntTag intTag) {
    return new NBTTagInt(intTag.getValue());
  }

  public NBTTagList map(ListTag tagList) {
    NBTTagList nbtTagList = new NBTTagList();

    tagList.getTags()
        .forEach(tag -> nbtTagList.appendTag(map(tag)));

    return nbtTagList;
  }

  public NBTTagCompound map(CompoundTag compoundTag) {
    NBTTagCompound nbtTagCompound = new NBTTagCompound();

    compoundTag.getTags()
        .forEach(tag ->
            nbtTagCompound.setTag(tag.getKey(), map(tag.getValue())));

    return nbtTagCompound;
  }
}
