import { setGlobalOptions } from "firebase-functions/v2";
import { FUNCTIONS_REGION } from "./config";

setGlobalOptions({
  region: FUNCTIONS_REGION,
  maxInstances: 20,
});

export {
  startCall,
  acceptCall,
  rejectCall,
  getLiveKitToken,
  endCall,
  handleMissedCall,
  expireRingingCalls,
} from "./calls";
