package libcore

import "testing"

func TestValidateConfiguration(t *testing.T) {
	for _, test := range []struct {
		name  string
		input string
		valid bool
	}{
		{"registered outbound", `{"outbounds":[{"type":"direct","tag":"direct"}]}`, true},
		{"invalid JSON", `{"outbounds":`, false},
		{"unregistered outbound", `{"outbounds":[{"type":"unregistered","tag":"example"}]}`, false},
	} {
		t.Run(test.name, func(t *testing.T) {
			err := ValidateConfiguration(test.input)
			if test.valid && err != nil {
				t.Fatalf("registered configuration was rejected: %v", err)
			}
			if !test.valid && err == nil {
				t.Fatalf("invalid configuration was accepted")
			}
		})
	}
}
