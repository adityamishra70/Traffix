package in.aditya.project.traffix.gateway.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// A target response, JSON-serialisable so it can be kept in Redis. Body is stored as bytes (Base64 in JSON).
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class StoredResponse {

    private int status;
    private Map<String, List<String>> headers = new LinkedHashMap<String, List<String>>();
    private byte[] body = new byte[0];
}
