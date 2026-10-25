package com.github.fnar.minecraft.tag;

public sealed interface Tag permits IntTag, StringTag, CompoundTag, ListTag {

  TagType getType();

}
