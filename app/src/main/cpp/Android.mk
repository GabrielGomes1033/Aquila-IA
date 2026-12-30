LOCAL_PATH := $(call my-dir)
include $(CLEAR_VARS)
# só a parte do espeak-ng que transforma texto em fonemas (GPL-3.0)
E := espeak-ng/src
LOCAL_MODULE := aquila-fonemas
LOCAL_SRC_FILES := fonemas.c \
    $(addprefix $(E)/libespeak-ng/,common.c mnemonics.c error.c ieee80.c compiledata.c compiledict.c dictionary.c \
        encoding.c intonation.c langopts.c numbers.c phoneme.c phonemelist.c readclause.c setlengths.c soundicon.c spect.c \
        ssml.c synthdata.c synthesize.c tr_languages.c translate.c translateword.c voices.c wavegen.c speech.c espeak_api.c) \
    $(addprefix $(E)/ucd-tools/src/,case.c categories.c ctype.c proplist.c scripts.c tostring.c)
LOCAL_C_INCLUDES := $(LOCAL_PATH) $(LOCAL_PATH)/$(E)/include $(LOCAL_PATH)/$(E)/ucd-tools/src/include
LOCAL_CFLAGS := -O2 -fwrapv -fvisibility=hidden -w -DLIBESPEAK_NG_EXPORT=1 -DPATH_ESPEAK_DATA=\"/\"
include $(BUILD_SHARED_LIBRARY)
