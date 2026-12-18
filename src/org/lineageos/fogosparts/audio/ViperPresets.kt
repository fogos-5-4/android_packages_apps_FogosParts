/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.audio

/**
 * Lookup tables, preference keys, and preset definitions for the ViPER4Android FX engine.
 */
object ViperPresets {

    data class EqPreset(val name: String, val gainsCsv: String)
    data class DynamicDevice(val name: String, val coeffs: String)

    // Master limiter output gain table (-40.0 dB .. +6.0 dB, index 11 = 0.0 dB)
    val OUTPUT_VOLUME_LABELS = arrayOf(
        "-40.0", "-26.0", "-20.0", "-14.0", "-10.5", "-8.0", "-6.0", "-4.4",
        "-3.0", "-1.9", "-1.0", "0.0", "0.8", "1.6", "2.3", "2.9",
        "3.5", "4.1", "4.6", "5.1", "5.6", "6.0"
    )
    val OUTPUT_VOLUME_VALUES = intArrayOf(
        1, 5, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100,
        110, 120, 130, 140, 150, 160, 170, 180, 190, 200
    )

    // Output limiter & playback gain threshold dB table (-10.5 dB .. 0.0 dB)
    val OUTPUT_DB_LABELS = arrayOf("-10.5", "-6.0", "-3.0", "-1.9", "-1.0", "0.0")
    val OUTPUT_DB_VALUES = intArrayOf(30, 50, 70, 80, 90, 100)

    // Playback gain effect ratio & max gain factor
    val PLAYBACK_GAIN_RATIOS = arrayOf("Slight", "Moderate", "Extreme")
    val PLAYBACK_GAIN_RATIO_VALUES = intArrayOf(50, 100, 300)
    val MULTI_FACTOR_LABELS = arrayOf("1x", "2x", "3x", "4x", "5x", "6x", "7x", "8x", "9x", "10x", "30x")
    val MULTI_FACTOR_VALUES = intArrayOf(100, 200, 300, 400, 500, 600, 700, 800, 900, 1000, 3000)

    // Reverberation display labels (m^2 and m)
    val REVERB_ROOM_SIZE_SQM = arrayOf("25", "36", "49", "64", "81", "100", "121", "203", "347", "652", "1200")
    val REVERB_ROOM_WIDTH_M = arrayOf("5", "6", "7", "8", "9", "10", "11", "14", "19", "26", "36")

    // ViPER Bass modes & dB boost labels
    val VBASS_MODES = arrayOf("Natural Bass", "Pure Bass+", "Subwoofer")
    val VBASS_BOOST_DB = arrayOf(
        "3.5", "6.0", "8.0", "10.0", "11.0", "12.0",
        "13.0", "14.0", "14.8", "15.6", "16.3", "17.0"
    )

    // ViPER Clarity modes & dB boost labels
    val VCLARITY_MODES = arrayOf("Natural", "OZone+", "XHiFi")
    val VCLARITY_BOOST_DB = arrayOf(
        "0.0", "3.5", "6.0", "8.0", "10.0", "11.0", "12.0", "13.0", "14.0", "14.8"
    )

    val CURE_LEVELS = arrayOf("Slight", "Moderate", "Extreme")
    val ANALOGX_LEVELS = arrayOf("Slight", "Moderate", "Extreme")

    val EQ_BAND_LABELS = arrayOf(
        "31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz",
        "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz"
    )

    val EQ_PRESETS = listOf(
        EqPreset("Flat", "0.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0"),
        EqPreset("Deep", "4.0;4.0;0.5;0.0;0.0;0.0;0.0;1.5;-4.0;-4.5;"),
        EqPreset("Bass booster", "10.0;6.5;4.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;"),
        EqPreset("Bass reducer", "-10.5;-6.5;-4.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;"),
        EqPreset("Bass head", "9.5;8.5;6.5;4.0;1.5;-1.0;0.0;2.0;4.0;6.0"),
        EqPreset("Bass midrange", "7.0;6.5;5.0;4.5;5.5;6.0;5.0;3.5;2.0;0.5"),
        EqPreset("Bass & treble booster", "8.0;7.5;4.0;0.0;-3.0;-1.5;3.0;6.5;9.0;10.5"),
        EqPreset("Ultra bass", "10.5;4.0;-1.5;0.0;-1.0;-1.0;0.0;1.5;-4.0;-10.5;"),
        EqPreset("Extreme sub-bass", "12.0;10.0;-2.0;-7.0;-9.0;-9.0;-9.0;-9.0;-9.0;-9.0"),
        EqPreset("Treble booster", "0.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;4.0;6.5;"),
        EqPreset("Treble reducer", "0.0;0.0;0.0;0.0;0.0;0.0;0.0;0.0;-4.0;-6.5;"),
        EqPreset("Airiness booster", "-6.0;-4.5;-1.5;2.0;4.5;7.0;9.5;11.0;11.5;12.0"),
        EqPreset("Treble brightness", "0.0;0.0;0.1;0.8;3.5;6.0;7.0;7.3;7.5;7.0"),
        EqPreset("Sibilance reducer", "0.0;0.0;-1.5;-3.0;-5.0;-7.0;-9.0;-6.0;-3.0;0.0"),
        EqPreset("Midrange presence", "-2.0;0.5;3.0;5.5;7.0;6.5;4.0;1.5;-1.0;-3.5"),
        EqPreset("Midrange balance", "-4.5;-4.5;-1.5;1.5;4.5;4.5;1.5;0.0;-4.5;-6.0"),
        EqPreset("Warm midrange", "2.5;3.0;4.5;5.5;4.0;2.5;0.5;-1.0;-2.5;-4.0"),
        EqPreset("Crisp clarity", "2.0;1.5;0.0;-1.5;-2.0;0.0;2.5;4.0;5.5;7.0;"),
        EqPreset("Detail enhancer", "-4.0;-2.0;1.5;4.5;7.0;9.5;11.0;9.5;7.0;4.5"),
        EqPreset("HD audio enhancer", "6.0;-2.5;0.5;2.5;1.0;2.5;5.0;6.0;5.0;2.5"),
        EqPreset("Vocal clarity", "-3.0;-1.5;1.0;3.5;6.0;8.0;7.5;5.0;2.5;0.0"),
        EqPreset("Vocal booster", "-2.5;-2.5;0.0;0.0;0.0;0.0;0.6;3.5;1.5;-2.0;"),
        EqPreset("Small speakers", "6.5;6.5;4.0;0.0;0.0;0.0;0.0;0.0;-6.5;-4.0;"),
        EqPreset("Retro 8-bit", "-5.0;-3.0;0.0;3.0;6.0;9.0;11.0;10.0;8.0;6.0"),
        EqPreset("Acoustic", "4.5;4.5;3.5;1.2;1.0;0.5;1.4;1.75;3.5;2.5;"),
        EqPreset("Blues", "-3.0;3.0;3.0;6.0;3.0;2.0;2.0;-1.0;-3.0;-3.0"),
        EqPreset("Brazilian Funk", "10.0;9.5;6.0;2.0;4.5;7.0;8.5;7.0;4.5;2.0"),
        EqPreset("Classical", "4.0;4.0;3.25;1.0;0.0;0.0;-1.0;-0.5;2.0;3.5;"),
        EqPreset("Country", "2.0;3.0;4.0;5.0;6.0;7.0;8.0;7.5;6.0;4.5"),
        EqPreset("Dance", "6.0;5.0;3.0;1.0;0.0;2.0;3.0;4.0;2.0;1.0"),
        EqPreset("Electronic", "8.0;7.5;5.0;2.5;4.0;6.5;9.0;11.0;7.5;5.0"),
        EqPreset("Funk", "7.5;7.0;6.5;5.0;6.0;7.5;8.0;7.0;5.5;4.0"),
        EqPreset("Hip-Hop", "5.0;4.0;3.6;3.2;3.0;0.0;0.5;1.0;2.0;3.0"),
        EqPreset("House", "8.0;7.0;4.5;3.0;5.5;7.5;8.0;9.5;10.0;11.0"),
        EqPreset("Jazz", "6.5;3.5;2.0;1.0;0.0;-2.0;0.0;2.0;4.0;5.0"),
        EqPreset("K-Pop", "5.0;6.0;4.5;3.0;5.5;7.0;8.5;10.0;9.0;7.5"),
        EqPreset("Lo-Fi", "6.0;4.0;2.0;0.0;1.0;3.0;1.0;0.0;-0.5;-1.0"),
        EqPreset("Metal", "4.0;3.0;2.0;1.0;5.0;9.0;8.0;5.0;3.0;0.0"),
        EqPreset("Pop", "6.5;6.0;5.0;4.0;5.5;7.0;8.5;9.0;8.5;7.0"),
        EqPreset("Reggae", "9.0;8.5;6.0;4.0;5.5;7.0;5.0;3.0;1.5;0.0"),
        EqPreset("Rock", "4.5;4.5;2.75;0.0;0.0;0.0;0.0;-0.5;2.75;4.0;"),
        EqPreset("R&B", "4.0;3.0;2.0;1.0;1.0;1.0;3.0;-5.0;5.0;5.0;"),
        EqPreset("Samba", "7.0;6.5;5.0;4.5;5.5;6.0;6.5;7.0;5.5;4.0"),
        EqPreset("Sertanejo", "6.5;5.0;4.0;3.5;5.0;6.5;4.0;6.5;4.0;2.0"),
        EqPreset("Techno", "6.0;6.0;0.0;-3.0;-2.0;0.0;3.5;7.5;8.0;7.5"),
        EqPreset("Analog vinyl", "4.0;3.5;2.0;1.5;-1.0;-2.5;-4.0;-6.0;-8.0;-10.0;"),
        EqPreset("ASMR enhancer", "-2.0;-1.5;0.0;2.0;4.5;6.0;7.5;8.0;7.0;5.0;"),
        EqPreset("Kids safe mode", "-6.0;-4.0;-2.0;0.0;1.0;0.0;-2.0;-4.0;-6.0;-8.0;"),
        EqPreset("Cinema mode", "8.0;6.5;3.0;0.0;-1.5;-2.0;1.5;4.0;5.5;4.0;"),
        EqPreset("Immersive gaming+", "-1.5;2.0;3.5;1.0;4.0;6.0;7.5;8.0;5.0;3.0;"),
        EqPreset("Concert hall", "1.5;2.0;3.5;4.0;3.0;1.5;0.0;-1.5;-3.0;-4.5;"),
        EqPreset("Nightclub bass", "9.5;8.0;5.5;3.0;4.5;6.0;7.5;9.0;7.0;5.0"),
        EqPreset("Podcast optimizer", "-9.0;-7.0;-4.0;2.0;4.5;6.0;5.5;3.0;0.0;-3.0;"),
        EqPreset("Studio reference", "0.5;0.0;-0.5;0.0;0.5;0.0;-0.5;0.0;0.5;0.0;"),
        EqPreset("Telephone midrange", "-12.0;-10.0;-6.0;4.0;8.0;10.0;8.0;6.0;4.0;2.0;"),
        EqPreset("Voice chat clarity", "-8.0;-6.0;-3.0;2.0;4.0;6.0;5.0;3.0;1.0;-1.0;"),
    )

    val DYNAMIC_SYSTEM_DEVICES = listOf(
        DynamicDevice("Extreme headphone V2", "140;6200;40;60;10;80"),
        DynamicDevice("High-End headphone V2", "180;5800;55;80;10;70"),
        DynamicDevice("Common headphone V2", "300;5600;60;105;10;50"),
        DynamicDevice("Low-End headphone V2", "600;5400;60;105;10;20"),
        DynamicDevice("Common earphone V2", "100;5600;40;80;50;50"),
        DynamicDevice("Extreme headphone V1", "1200;6200;40;80;0;20"),
        DynamicDevice("High-End headphone V1", "1000;6200;40;80;0;10"),
        DynamicDevice("Common headphone V1", "800;6200;40;80;10;0"),
        DynamicDevice("Common earphone V1", "400;6200;40;80;10;0"),
        DynamicDevice("Apple earphone", "1200;6200;50;90;15;10"),
        DynamicDevice("Monster earphone", "1000;6200;50;90;30;10"),
        DynamicDevice("Motorola earphone", "1100;6200;60;100;20;0"),
        DynamicDevice("Philips earphone", "1200;6200;50;100;10;50"),
        DynamicDevice("SHP2000", "1200;6200;60;100;0;30"),
        DynamicDevice("SHP9000", "1200;6200;40;80;0;30"),
        DynamicDevice("Unknown type I", "1000;6200;60;100;0;0"),
        DynamicDevice("Unknown type II", "1000;6200;60;120;0;0"),
        DynamicDevice("Unknown type III", "1000;6200;80;140;0;0"),
        DynamicDevice("Unknown type IV", "800;6200;80;140;0;0"),
        DynamicDevice("Device default definition", "0;0;0;0;0;0"),
        DynamicDevice("Open-back over-ear headphone", "200;6000;50;100;10;80"),
        DynamicDevice("Closed-back over-ear headphone", "50;6200;40;80;50;90"),
        DynamicDevice("Hi-Res in-ear monitor", "20;5800;30;70;5;70"),
        DynamicDevice("Bass enhanced DJ headphone", "10;5000;20;60;100;120"),
        DynamicDevice("Wireless ANC over-ear headphone", "100;5900;45;90;40;85"),
        DynamicDevice("Vintage tube amplified headphone", "150;5700;35;85;30;95"),
        DynamicDevice("Gaming surround sound headset", "80;6100;25;65;25;105"),
        DynamicDevice("Broadcast monitoring headphone", "30;5500;15;50;15;75"),
        DynamicDevice("Portable foldable on-ear headphone", "120;6000;55;95;20;88"),
        DynamicDevice("Retro on-ear headphone", "90;5400;40;75;35;92"),
        DynamicDevice("Noise isolating in-ear headphone", "40;5600;30;60;60;98"),
        DynamicDevice("Stage in-ear monitor", "60;6200;50;100;12;82"),
        DynamicDevice("Balanced armature in-ear earphone", "70;5900;45;85;8;72"),
        DynamicDevice("Hybrid driver in-ear earphone", "15;5300;20;55;70;102"),
        DynamicDevice("True wireless ANC in-ear earphone", "110;5700;40;80;45;87"),
        DynamicDevice("High fidelity in-ear earphone", "25;5800;35;70;18;78"),
        DynamicDevice("Sports waterproof in-ear earphone", "130;6000;50;90;55;96"),
        DynamicDevice("Semi open earbud earphone", "140;5500;45;75;22;83"),
        DynamicDevice("Vocal focused earbud earphone", "160;5400;30;65;32;91"),
        DynamicDevice("Bone conduction headphone", "180;5000;25;60;80;110"),
        DynamicDevice("Tactical bone conduction headset", "190;5700;40;80;28;84"),
        DynamicDevice("Hi-End bone conduction system", "200;5900;50;90;38;94"),
        DynamicDevice("Safety bone conduction headphone", "210;5600;45;85;20;89"),
        DynamicDevice("Neckband wireless earphone", "50;6000;40;70;42;86"),
        DynamicDevice("Fitness clip-on earphone", "220;5500;35;65;65;99"),
        DynamicDevice("Business neckband headset", "230;6200;50;100;16;76"),
        DynamicDevice("VR spatial audio headset", "240;5900;45;90;24;106"),
        DynamicDevice("3D binaural recording headphone", "18;5800;30;70;14;74"),
        DynamicDevice("Cristal open-back headphone", "250;6000;40;80;10;81"),
        DynamicDevice("True wireless over-ear headphone", "30;5700;35;75;30;93"),
        DynamicDevice("Bluetooth on-ear headphone", "260;5500;25;65;40;97"),
        DynamicDevice("Ultra-Light wireless headphone", "270;6200;50;90;15;79"),
        DynamicDevice("Noise-Canceling wireless headphone", "15;5400;20;60;75;103"),
        DynamicDevice("Multi-Point wireless headphone", "280;5900;45;85;20;77"),
        DynamicDevice("Hi-Res wireless headphone", "290;6000;50;95;12;71"),
        DynamicDevice("True wireless sport earphone", "40;5700;35;70;60;101"),
        DynamicDevice("ANC true wireless earphone", "300;5500;30;65;50;90"),
        DynamicDevice("Hi-Res true wireless earphone", "20;6200;40;80;8;73"),
        DynamicDevice("Gaming true wireless earphone", "310;5900;45;90;25;107"),
        DynamicDevice("Bass-Enhanced true wireless earphone", "10;5400;20;55;85;109"),
        DynamicDevice("Nearfield studio monitor", "320;6000;50;100;18;82"),
        DynamicDevice("Midfield studio monitor", "330;5700;45;85;22;94"),
        DynamicDevice("Broadcast studio monitor", "340;5500;35;70;55;98"),
        DynamicDevice("Subwoofer studio monitor", "5;5400;20;60;90;115"),
        DynamicDevice("Full range studio monitor", "350;6200;50;90;15;78"),
        DynamicDevice("6x9 car speaker", "360;5700;35;75;65;100"),
        DynamicDevice("Taramps enhancer", "12;5500;25;65;80;112"),
        DynamicDevice("Car door speaker", "370;6000;40;80;45;92"),
        DynamicDevice("Car audio subwoofer", "8;5400;20;55;95;120"),
        DynamicDevice("Car audio amplifier", "380;5700;35;70;35;87"),
        DynamicDevice("Guitar tube amplifier", "390;5500;25;65;70;104"),
        DynamicDevice("Bass guitar amplifier", "15;5400;20;60;85;114"),
        DynamicDevice("Keyboard amplifier", "400;6200;50;90;20;76"),
        DynamicDevice("Violin preamp DI", "410;5700;35;75;10;70"),
        DynamicDevice("Drum trigger module", "420;5500;25;65;50;99"),
        DynamicDevice("Hi-Fi bookshelf speaker", "430;6200;40;80;25;91"),
        DynamicDevice("Floorstanding tower speaker", "25;5700;35;70;75;108"),
        DynamicDevice("5.1.2 Soundbar", "440;6000;50;90;30;106"),
        DynamicDevice("Vinyl turntable system", "450;5500;25;65;60;95"),
        DynamicDevice("Hi-Res network player", "460;6200;40;80;15;80"),
        DynamicDevice("Tinnitus masking headphone", "470;5700;35;70;40;93"),
        DynamicDevice("Hearing aid headphone", "480;6000;50;90;20;85"),
        DynamicDevice("Field recording headphone", "490;5700;35;75;18;79"),
        DynamicDevice("Broadcast headset", "500;6200;40;80;22;88"),
        DynamicDevice("Karaoke pro system", "510;5700;25;65;55;97"),
        DynamicDevice("Portable Bluetooth speaker", "520;6000;40;90;45;94"),
        DynamicDevice("Mini PA system", "530;6200;50;100;30;102"),
        DynamicDevice("Portable DJ controller", "20;5500;25;60;80;111"),
        DynamicDevice("Field monitor speaker", "540;5700;35;70;15;83"),
        DynamicDevice("Portable subwoofer", "10;5400;20;55;90;118"),
        DynamicDevice("Ambisonic microphone", "550;6200;40;80;20;107"),
        DynamicDevice("3D audio headphone", "560;5700;35;75;25;96"),
        DynamicDevice("Binaural recording headphone", "570;6200;40;90;10;74"),
        DynamicDevice("ASMR recording kit", "580;5700;25;65;18;86"),
        DynamicDevice("Vintage audio system", "35;5500;20;60;70;103"),
        DynamicDevice("Smart home speaker", "590;6200;40;80;40;92"),
        DynamicDevice("Multi-room audio system", "600;5700;35;75;22;81"),
        DynamicDevice("Hi-Res DAC", "610;6200;50;90;12;72"),
        DynamicDevice("Analog synthesizer", "620;5500;25;65;65;105"),
        DynamicDevice("Digital audio workstation", "630;5700;35;70;15;84"),
        DynamicDevice("pittvandewitt flavor #1", "180;5400;40;60;50;0"),
        DynamicDevice("pittvandewitt flavor #2", "1200;6000;40;60;0;80"),
        DynamicDevice("pittvandewitt flavor #3", "140;5400;40;60;0;0"),
    )

    fun parseEqValues(csv: String): FloatArray {
        val result = FloatArray(10)
        val tokens = csv.split(';').filter { it.isNotBlank() }
        for (i in 0 until minOf(10, tokens.size)) {
            val raw = tokens[i].trim()
            val v = (if (raw.startsWith(".")) "0$raw" else raw).toFloatOrNull() ?: 0f
            result[i] = v.coerceIn(-12f, 12f)
        }
        return result
    }

    fun formatEqValues(values: FloatArray): String =
        values.joinToString(";") { "%.1f".format(java.util.Locale.US, it) }
}
