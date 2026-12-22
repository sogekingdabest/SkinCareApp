package com.monsteraltech.skincare.body.mole.data.local

import androidx.room.TypeConverter
import com.monsteraltech.skincare.body.domain.BodyRegionId
import com.monsteraltech.skincare.body.domain.BodySide

class BodyRegionConverters {
    @TypeConverter fun read(value: String): BodyRegionId = BodyRegionId.fromValue(value) ?: BodyRegionId.UNKNOWN
    @TypeConverter fun write(value: BodyRegionId): String = value.value
    @TypeConverter fun readSide(value: String): BodySide = BodySide.fromValue(value) ?: BodySide.UNSPECIFIED
    @TypeConverter fun writeSide(value: BodySide): String = value.value
}
