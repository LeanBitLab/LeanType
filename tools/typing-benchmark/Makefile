# Run in the checkout being measured. Use the app's own translation units.
jni := app/src/main/jni
include $(jni)/NativeFileList.mk
build := build/host-typing
sources := $(LATIN_IME_JNI_SRC_FILES) $(addprefix src/,$(LATIN_IME_CORE_SRC_FILES))
objects := $(addprefix $(build)/,$(sources:.cpp=.o))
includes := -I$(jni)/src -I$(JAVA_HOME)/include -I$(JAVA_HOME)/include/linux

$(build)/libjni_latinime.so: $(objects)
	$(CXX) -shared $^ -o $@

$(build)/%.o: $(jni)/%.cpp
	@mkdir -p $(@D)
	@$(CXX) -O2 -std=c++17 -fPIC -MMD $(includes) -c $< -o $@

$(build)/direction_test: $(dir $(firstword $(MAKEFILE_LIST)))direction_test.cpp $(objects)
	@$(CXX) -O2 -std=c++17 $(includes) $^ -o $@

.PHONY: check
check: $(build)/direction_test
	$<

-include $(objects:.o=.d)
