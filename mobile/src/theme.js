import { Platform } from 'react-native';
export const C = { ink:'#0B1F33', card:'#0e2a45', teal:'#2BB5AC', mist:'#9DB2C4', orange:'#F28C28', snow:'rgb(230,237,243)', white:'#FFFFFF', line:'rgba(43,181,172,0.25)' };
export const MONO = Platform.select({ ios:'Menlo', android:'monospace', default:'monospace' });
export const CATS = { POTHOLE:'Pothole', BROKEN_LIGHT:'Broken light', ROAD_DAMAGE:'Road damage', WATER_LEAK:'Water leak', WASTE:'Waste', DAMAGED_SIGN:'Damaged sign', OTHER:'Other' };
export const TUNIS = { latitude:36.8065, longitude:10.1815, latitudeDelta:0.05, longitudeDelta:0.05 };
